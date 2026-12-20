package com.baarish.assistant

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener as AndroidSpeechListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs

class BaarishService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_START = "com.baarish.assistant.START"
        const val ACTION_PAUSE = "com.baarish.assistant.PAUSE"
        const val ACTION_RESUME = "com.baarish.assistant.RESUME"
        const val ACTION_STOP = "com.baarish.assistant.STOP"
        private const val CH_BG = "baarish_bg_channel"
        private const val CH_WAKE = "baarish_wake_channel"
        @Volatile var isRunning = false
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var speechService: SpeechService? = null
    private lateinit var geminiHelper: GeminiHelper
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var androidRecognizer: SpeechRecognizer? = null
    private var windowManager: WindowManager? = null
    private var floatingOrb: TextView? = null
    private var orbAnimator: ObjectAnimator? = null
    @Volatile private var isWakingUp = false
    private var inOverlayConversation = false
    private var silenceCount = 0

    private val voskListener = object : VoskListener {
        override fun onPartialResult(hypothesis: String?) = checkWakePhrase(hypothesis, "partial")
        override fun onResult(hypothesis: String?) = checkWakePhrase(hypothesis, "text")
        override fun onFinalResult(hypothesis: String?) = checkWakePhrase(hypothesis, "text")
        override fun onError(exception: Exception?) {
            stopWakeListening()
            if (isRunning && !isWakingUp && !inOverlayConversation) mainHandler.postDelayed({ startWakeListening() }, 1000)
        }
        override fun onTimeout() {}
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        geminiHelper = GeminiHelper(this)
        tts = TextToSpeech(this, this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val res = tts?.setLanguage(Locale("en", "IN"))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale.US)
        tts?.setSpeechRate(1.12f)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    if (inOverlayConversation && utteranceId?.startsWith("BG_CONT_") == true) startBackgroundListening()
                    else if (utteranceId?.startsWith("BG_BYE_") == true) finishOverlayConversation()
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post { if (inOverlayConversation && utteranceId?.startsWith("BG_CONT_") == true) startBackgroundListening() }
            }
        })
        ttsReady = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isRunning = false; endOverlayConversationNow(); stopWakeListening()
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
            }
            ACTION_PAUSE -> { endOverlayConversationNow(); stopWakeListening(); return START_STICKY }
            ACTION_RESUME -> { isWakingUp = false; if (!inOverlayConversation) startWakeListening(); return START_STICKY }
            else -> {
                val notif = buildForegroundNotification("Listening for 'Hey Baarish'...")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                else startForeground(101, notif)
                isRunning = true; isWakingUp = false; initModelAndListen(); return START_STICKY
            }
        }
    }

    private fun initModelAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (model != null) { startWakeListening(); return }
        Thread {
            try {
                val dir = File(filesDir, "vosk-model")
                val flag = File(dir, "model_ready.flag")
                if (!flag.exists()) { dir.deleteRecursively(); copyAssetFolder("model", dir); flag.createNewFile() }
                model = Model(dir.absolutePath)
                startWakeListening()
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun copyAssetFolder(assetPath: String, destDir: File) {
        val list = assets.list(assetPath) ?: return
        if (list.isEmpty()) {
            destDir.parentFile?.mkdirs()
            assets.open(assetPath).use { i -> FileOutputStream(destDir).use { o -> i.copyTo(o) } }
        } else {
            destDir.mkdirs()
            for (c in list) copyAssetFolder("$assetPath/$c", File(destDir, c))
        }
    }

    @Synchronized
    private fun startWakeListening() {
        val m = model ?: return
        if (speechService != null || inOverlayConversation) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        try { speechService = SpeechService(Recognizer(m, 16000.0f), 16000.0f).apply { startListening(voskListener) } }
        catch (e: Exception) { e.printStackTrace() }
    }

    @Synchronized
    private fun stopWakeListening() {
        try { speechService?.stop(); speechService?.shutdown() } catch (_: Exception) {} finally { speechService = null }
    }

    private fun checkWakePhrase(jsonStr: String?, key: String) {
        if (jsonStr.isNullOrEmpty() || isWakingUp || inOverlayConversation) return
        val text = try { JSONObject(jsonStr).optString(key, "").lowercase() } catch (_: Exception) { "" }
        if (text.isEmpty()) return
        val wakes = listOf("hey baarish", "hey barish", "hey parish", "hey varish", "hi baarish", "hi barish", "a barish", "hey bareesh", "hey boris", "baarish", "barish")
        if (wakes.any { text.contains(it) }) triggerWakeUp()
    }

    private fun triggerWakeUp() {
        isWakingUp = true
        stopWakeListening()
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked && Settings.canDrawOverlays(this)) {
            mainHandler.post { startOverlayConversation() }
            return
        }
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            pm.newWakeLock(PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "Baarish::WakeLock").acquire(5000L)
        } catch (_: Exception) {}
        val wakeIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra("WAKE_UP", true)
        }
        val pi = PendingIntent.getActivity(this, 0, wakeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notif = NotificationCompat.Builder(this, CH_WAKE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Baarish is listening").setContentText("Tap if screen did not open")
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pi, true).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(102, notif)
        try { startActivity(wakeIntent) } catch (_: Exception) {}
    }

    private fun startOverlayConversation() {
        val key = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("gemini_key", "") ?: ""
        inOverlayConversation = true; silenceCount = 0; showFloatingOrb()
        if (key.isEmpty()) { speakInBackground("Please open Baarish and save your Gemini API key in settings.", true); return }
        mainHandler.postDelayed({ if (inOverlayConversation) speakInBackground("Yes?", false) }, 120)
    }

    private fun speakInBackground(text: String, stopAfter: Boolean) {
        val clean = text.replace("*", "").replace("#", "")
        updateOrbVisual("SPEAKING")
        if (ttsReady) tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "${if (stopAfter) "BG_BYE_" else "BG_CONT_"}${System.currentTimeMillis()}")
        else if (stopAfter) finishOverlayConversation() else startBackgroundListening()
    }

    private fun startBackgroundListening() {
        if (!inOverlayConversation) return
        updateOrbVisual("LISTENING")
        destroyAndroidRecognizer()
        mainHandler.postDelayed({
            if (!inOverlayConversation) return@postDelayed
            androidRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : AndroidSpeechListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { updateOrbVisual("THINKING") }
                    override fun onError(error: Int) {
                        if (!inOverlayConversation) return
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                silenceCount++
                                if (silenceCount >= 2) { inOverlayConversation = false; speakInBackground("Going back to sleep.", true) }
                                else speakInBackground("Say that again?", false)
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> startBackgroundListening()
                            else -> finishOverlayConversation()
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        if (!inOverlayConversation) return
                        val userText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
                        if (userText.isEmpty()) {
                            silenceCount++
                            if (silenceCount >= 2) { inOverlayConversation = false; speakInBackground("Going back to sleep.", true) }
                            else startBackgroundListening()
                            return
                        }
                        silenceCount = 0
                        val lower = userText.lowercase()
                        if (lower in listOf("bye", "goodbye", "stop", "exit") || lower.contains("bye baarish") || lower.contains("that's all")) {
                            inOverlayConversation = false; speakInBackground("Okay, call me anytime!", true); return
                        }
                        updateOrbVisual("THINKING")
                        val key = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("gemini_key", "") ?: ""
                        Thread {
                            val reply = geminiHelper.sendMessage(key, userText)
                            mainHandler.post { if (inOverlayConversation) speakInBackground(reply, false) }
                        }.start()
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
            }
            androidRecognizer?.startListening(recIntent)
        }, 80)
    }

    private fun finishOverlayConversation() {
        endOverlayConversationNow(); isWakingUp = false
        if (isRunning) startWakeListening()
    }

    private fun endOverlayConversationNow() {
        inOverlayConversation = false; destroyAndroidRecognizer(); hideFloatingOrb()
    }

    private fun showFloatingOrb() {
        if (floatingOrb != null || !Settings.canDrawOverlays(this)) return
        val sz = (64 * resources.displayMetrics.density).toInt()
        val p = WindowManager.LayoutParams(sz, sz, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 24; y = 260 }
        val orb = TextView(this).apply { gravity = Gravity.CENTER; text = "🎙️"; textSize = 24f; setTextColor(Color.WHITE); elevation = 14f }
        var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var drag = false
        orb.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { ix = p.x; iy = p.y; tx = e.rawX; ty = e.rawY; drag = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (tx - e.rawX).toInt(); val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) drag = true
                    if (drag) { p.x = ix + dx; p.y = iy + dy; try { windowManager?.updateViewLayout(orb, p) } catch (_: Exception) {} }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!drag) { tts?.stop(); finishOverlayConversation() }; true }
                else -> false
            }
        }
        floatingOrb = orb
        try { windowManager?.addView(orb, p); updateOrbVisual("LISTENING") } catch (_: Exception) { floatingOrb = null }
    }

    private fun updateOrbVisual(state: String) {
        val orb = floatingOrb ?: return
        mainHandler.post {
            orbAnimator?.cancel()
            val (colors, icon) = when (state) {
                "LISTENING" -> intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#2563EB")) to "🎙️"
                "THINKING" -> intArrayOf(Color.parseColor("#A855F7"), Color.parseColor("#4F46E5")) to "✨"
                else -> intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#0284C7")) to "🔊"
            }
            orb.text = icon
            orb.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                shape = GradientDrawable.OVAL; setStroke(4, Color.parseColor("#88FFFFFF"))
            }
            orbAnimator = ObjectAnimator.ofPropertyValuesHolder(orb, PropertyValuesHolder.ofFloat("scaleX", 1f, 1.14f), PropertyValuesHolder.ofFloat("scaleY", 1f, 1.14f)).apply {
                duration = 550L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start()
            }
        }
    }

    private fun hideFloatingOrb() {
        mainHandler.post {
            orbAnimator?.cancel(); orbAnimator = null
            floatingOrb?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
            floatingOrb = null
        }
    }

    private fun destroyAndroidRecognizer() {
        try { androidRecognizer?.destroy() } catch (_: Exception) {} finally { androidRecognizer = null }
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_BG, "Baarish Background Listener", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_WAKE, "Baarish Wake Alert", NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
    }

    private fun buildForegroundNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH_BG).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Baarish AI").setContentText(text).setContentIntent(pi).setOngoing(true).build()
    }

    override fun onDestroy() {
        isRunning = false; endOverlayConversationNow(); tts?.shutdown(); stopWakeListening()
        model?.close(); model = null; super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getBoolean("service_enabled", false)) {
            ContextCompat.startForegroundService(context, Intent(context, BaarishService::class.java).apply { action = BaarishService.ACTION_START })
        }
    }
}
