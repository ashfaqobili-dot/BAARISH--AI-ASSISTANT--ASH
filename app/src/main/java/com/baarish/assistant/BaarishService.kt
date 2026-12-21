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
import android.text.TextUtils
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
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

class BaarishService : Service() {

    companion object {
        const val ACTION_START = "com.baarish.assistant.START"
        const val ACTION_PAUSE = "com.baarish.assistant.PAUSE"
        const val ACTION_RESUME = "com.baarish.assistant.RESUME"
        const val ACTION_STOP = "com.baarish.assistant.STOP"
        private const val CH_BG = "baarish_bg_channel"
        private const val CH_WAKE = "baarish_wake_channel"
        @Volatile var isRunning = false
        @Volatile var lastHeardDebug = "Waiting..."
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var speechService: SpeechService? = null
    private lateinit var geminiHelper: GeminiHelper
    private lateinit var voiceEngine: VoiceEngine
    private var androidRecognizer: SpeechRecognizer? = null
    private var windowManager: WindowManager? = null
    private var popupRoot: LinearLayout? = null
    private var popupOrb: TextView? = null
    private var popupStatus: TextView? = null
    private var popupText: TextView? = null
    private var orbAnimator: ObjectAnimator? = null
    @Volatile private var isWakingUp = false
    private var inOverlayConversation = false
    private var silenceCount = 0
    private var lastNotifUpdate = 0L

    private val voskListener = object : VoskListener {
        override fun onPartialResult(hypothesis: String?) = checkWakePhrase(hypothesis, "partial", false)
        override fun onResult(hypothesis: String?) = checkWakePhrase(hypothesis, "text", true)
        override fun onFinalResult(hypothesis: String?) = checkWakePhrase(hypothesis, "text", true)
        override fun onError(exception: Exception?) {
            stopWakeListening()
            updateBgNotification("Mic retrying... (${exception?.message ?: "busy"})")
            if (isRunning && !isWakingUp && !inOverlayConversation) mainHandler.postDelayed({ startWakeListening() }, 1200)
        }
        override fun onTimeout() {}
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        geminiHelper = GeminiHelper(this)
        voiceEngine = VoiceEngine(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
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
                val notif = buildForegroundNotification("Starting 'Hey Baarish'...")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                else startForeground(101, notif)
                isRunning = true; isWakingUp = false; initModelAndListen(); return START_STICKY
            }
        }
    }

    private fun initModelAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            updateBgNotification("❌ Mic permission missing!"); return
        }
        if (model != null) { startWakeListening(); return }
        updateBgNotification("Loading offline voice model...")
        Thread {
            try {
                val dir = File(filesDir, "vosk-model")
                val flag = File(dir, "model_ready.flag")
                if (!flag.exists()) { dir.deleteRecursively(); copyAssetFolder("model", dir); flag.createNewFile() }
                model = Model(dir.absolutePath)
                startWakeListening()
            } catch (e: Exception) {
                updateBgNotification("❌ Model error: ${e.message}")
            }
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
        try {
            speechService = SpeechService(Recognizer(m, 16000.0f), 16000.0f).apply { startListening(voskListener) }
            updateBgNotification("✅ Active: Say 'Hey Baarish'")
        } catch (e: Exception) {
            updateBgNotification("❌ Mic busy: ${e.message}")
        }
    }

    @Synchronized
    private fun stopWakeListening() {
        try { speechService?.stop(); speechService?.shutdown() } catch (_: Exception) {} finally { speechService = null }
    }

    private fun checkWakePhrase(jsonStr: String?, key: String, isFinal: Boolean) {
        if (jsonStr.isNullOrEmpty() || isWakingUp || inOverlayConversation) return
        val text = try { JSONObject(jsonStr).optString(key, "").trim().lowercase() } catch (_: Exception) { "" }
        if (text.isEmpty()) return

        lastHeardDebug = text
        val now = System.currentTimeMillis()
        if (isFinal || now - lastNotifUpdate > 1600) {
            lastNotifUpdate = now
            updateBgNotification("✅ Active (Heard: \"$text\")")
        }

        val wakes = listOf(
            "hey baarish", "hey barish", "hey parish", "hey varish", "hi baarish", "hi barish",
            "a barish", "hey bareesh", "hey boris", "hey barry", "hey harish", "hey paresh",
            "hey naresh", "hey polish", "hey british", "hey body", "hey buddies", "hey boys",
            "baarish", "barish", "bareesh"
        )
        if (wakes.any { text.contains(it) }) triggerWakeUp()
    }

    private fun triggerWakeUp() {
        isWakingUp = true; stopWakeListening()
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked && Settings.canDrawOverlays(this)) {
            mainHandler.post { startOverlayConversation() }; return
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
        val notif = NotificationCompat.Builder(this, CH_WAKE).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Baarish is listening").setContentText("Tap to open Baarish")
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pi, true).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(102, notif)
        try { startActivity(wakeIntent) } catch (_: Exception) {}
    }

    private fun startOverlayConversation() {
        val prefs = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
        val prov = prefs.getString("active_provider", "gemini") ?: "gemini"
        val key = prefs.getString("key_$prov", null)?.takeIf { it.isNotEmpty() } ?: (prefs.getString("gemini_key", "") ?: "")
        inOverlayConversation = true; silenceCount = 0; showSiriPopup()
        if (key.isEmpty()) { speakInBackground("Please open Baarish and connect your AI model in settings.", true); return }
        mainHandler.postDelayed({ if (inOverlayConversation) speakInBackground("Yes?", false) }, 100)
    }

    private fun speakInBackground(text: String, stopAfter: Boolean) {
        val clean = text.replace("*", "").replace("#", "")
        updatePopupVisual("SPEAKING", clean)
        voiceEngine.speak(clean) {
            if (stopAfter || !inOverlayConversation) finishOverlayConversation()
            else startBackgroundListening()
        }
    }

    private fun startBackgroundListening() {
        if (!inOverlayConversation) return
        updatePopupVisual("LISTENING", null)
        destroyAndroidRecognizer()
        mainHandler.postDelayed({
            if (!inOverlayConversation) return@postDelayed
            androidRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : AndroidSpeechListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { updatePopupVisual("THINKING", null) }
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
                        updatePopupVisual("THINKING", "You: $userText")
                        val lower = userText.lowercase()
                        if (lower in listOf("bye", "goodbye", "stop", "exit") || lower.contains("bye baarish") || lower.contains("that's all")) {
                            inOverlayConversation = false; speakInBackground("Okay, call me anytime!", true); return
                        }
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
            val lang = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("speech_lang", "en-IN") ?: "en-IN"
            val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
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
        inOverlayConversation = false; voiceEngine.stop(); destroyAndroidRecognizer(); hideSiriPopup()
    }

    private fun showSiriPopup() {
        if (popupRoot != null || !Settings.canDrawOverlays(this)) return
        val d = resources.displayMetrics.density
        val widthPx = (resources.displayMetrics.widthPixels * 0.92).toInt()
        val params = WindowManager.LayoutParams(
            widthPx, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (28 * d).toInt() }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
            elevation = 24f
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#F5070B18"), Color.parseColor("#F5111834"))).apply {
                cornerRadius = 26f * d; setStroke(3, Color.parseColor("#886366F1"))
            }
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val orbSz = (42 * d).toInt()
        val orb = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(orbSz, orbSz)
            gravity = Gravity.CENTER; text = "✦"; textSize = 18f; setTextColor(Color.WHITE)
        }
        val statusTv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = (12 * d).toInt() }
            text = "BAARISH AI • Listening..."; textSize = 14f; setTextColor(Color.parseColor("#38BDF8"))
        }
        val closeBtn = TextView(this).apply {
            text = "✕"; textSize = 18f; setTextColor(Color.parseColor("#94A3B8"))
            setPadding((12 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
            setOnClickListener { finishOverlayConversation() }
        }
        header.addView(orb); header.addView(statusTv); header.addView(closeBtn)

        val bodyTv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() }
            text = "Speak naturally..."; textSize = 15f; setTextColor(Color.parseColor("#F1F5F9"))
            maxLines = 5; ellipsize = TextUtils.TruncateAt.END
        }
        card.addView(header); card.addView(bodyTv)
        popupRoot = card; popupOrb = orb; popupStatus = statusTv; popupText = bodyTv

        try { windowManager?.addView(card, params); updatePopupVisual("LISTENING", null) }
        catch (_: Exception) { popupRoot = null }
    }

    private fun updatePopupVisual(state: String, bodyMessage: String?) {
        val orb = popupOrb ?: return
        mainHandler.post {
            orbAnimator?.cancel()
            val (colors, icon, label) = when (state) {
                "LISTENING" -> Triple(intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#3B82F6")), "◉", "BAARISH AI • Listening...")
                "THINKING" -> Triple(intArrayOf(Color.parseColor("#A855F7"), Color.parseColor("#6366F1")), "✦", "BAARISH AI • Thinking...")
                else -> Triple(intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#06B6D4")), "◈", "BAARISH AI • Speaking...")
            }
            orb.text = icon
            orb.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                shape = GradientDrawable.OVAL; setStroke(3, Color.parseColor("#99FFFFFF"))
            }
            popupStatus?.text = label
            popupStatus?.setTextColor(Color.parseColor(when (state) {
                "LISTENING" -> "#38BDF8"; "THINKING" -> "#C084FC"; else -> "#34D399"
            }))
            if (!bodyMessage.isNullOrEmpty()) popupText?.text = bodyMessage
            orbAnimator = ObjectAnimator.ofPropertyValuesHolder(orb, PropertyValuesHolder.ofFloat("scaleX", 1f, 1.15f), PropertyValuesHolder.ofFloat("scaleY", 1f, 1.15f)).apply {
                duration = 500L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start()
            }
        }
    }

    private fun hideSiriPopup() {
        mainHandler.post {
            orbAnimator?.cancel(); orbAnimator = null
            popupRoot?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
            popupRoot = null; popupOrb = null; popupStatus = null; popupText = null
        }
    }

    private fun destroyAndroidRecognizer() {
        try { androidRecognizer?.destroy() } catch (_: Exception) {} finally { androidRecognizer = null }
    }

    private fun updateBgNotification(text: String) {
        if (!isRunning) return
        try { getSystemService(NotificationManager::class.java).notify(101, buildForegroundNotification(text)) } catch (_: Exception) {}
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
        isRunning = false; endOverlayConversationNow(); voiceEngine.shutdown(); stopWakeListening()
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
