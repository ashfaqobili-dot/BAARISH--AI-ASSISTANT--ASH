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
        private const val CHANNEL_BG = "baarish_bg_channel"
        private const val CHANNEL_WAKE = "baarish_wake_channel"
        private const val NOTIF_BG_ID = 101
        private const val NOTIF_WAKE_ID = 102

        @Volatile
        var isRunning = false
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

    @Volatile
    private var isWakingUp = false
    private var inOverlayConversation = false
    private var silenceCount = 0

    private val voskListener = object : VoskListener {
        override fun onPartialResult(hypothesis: String?) = checkWakePhrase(hypothesis, "partial")
        override fun onResult(hypothesis: String?) = checkWakePhrase(hypothesis, "text")
        override fun onFinalResult(hypothesis: String?) = checkWakePhrase(hypothesis, "text")
        override fun onError(exception: Exception?) {
            stopWakeListening()
            if (isRunning && !isWakingUp && !inOverlayConversation) {
                mainHandler.postDelayed({ startWakeListening() }, 1000)
            }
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
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("en", "IN"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
            tts?.setSpeechRate(1.12f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (inOverlayConversation && utteranceId?.startsWith("BG_CONT_") == true) {
                            startBackgroundListening()
                        } else if (utteranceId?.startsWith("BG_BYE_") == true) {
                            finishOverlayConversation()
                        }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (inOverlayConversation && utteranceId?.startsWith("BG_CONT_") == true) {
                            startBackgroundListening()
                        }
                    }
                }
            })
            ttsReady = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isRunning = false
                endOverlayConversationNow()
                stopWakeListening()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                endOverlayConversationNow()
                stopWakeListening()
                return START_STICKY
            }
            ACTION_RESUME -> {
                isWakingUp = false
                if (!inOverlayConversation) startWakeListening()
                return START_STICKY
            }
            else -> {
                val notification = buildForegroundNotification("Listening for 'Hey Baarish'...")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_BG_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(NOTIF_BG_ID, notification)
                }
                isRunning = true
                isWakingUp = false
                initModelAndListen()
                return START_STICKY
            }
        }
    }

    private fun initModelAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (model != null) {
            startWakeListening()
            return
        }

        Thread {
            try {
                val modelDir = File(filesDir, "vosk-model")
                val flagFile = File(modelDir, "model_ready.flag")
                if (!flagFile.exists()) {
                    modelDir.deleteRecursively()
                    copyAssetFolder("model", modelDir)
                    flagFile.createNewFile()
                }
                model = Model(modelDir.absolutePath)
                startWakeListening()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }

    private fun copyAssetFolder(assetPath: String, destDir: File) {
        val list = assets.list(assetPath) ?: return
        if (list.isEmpty()) {
            destDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output -> input.copyTo(output) }
            }
        } else {
            destDir.mkdirs()
            for (child in list) copyAssetFolder("$assetPath/$child", File(destDir, child))
        }
    }

    @Synchronized
    private fun startWakeListening() {
        val loadedModel = model ?: return
        if (speechService != null || inOverlayConversation) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return

        try {
            val recognizer = Recognizer(loadedModel, 16000.0f)
            speechService = SpeechService(recognizer, 16000.0f).apply {
                startListening(voskListener)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Synchronized
    private fun stopWakeListening() {
        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (_: Exception) {
        } finally {
            speechService = null
        }
    }

    private fun checkWakePhrase(jsonStr: String?, key: String) {
        if (jsonStr.isNullOrEmpty() || isWakingUp || inOverlayConversation) return
        val text = try {
            JSONObject(jsonStr).optString(key, "").lowercase()
        } catch (_: Exception) {
            ""
        }
        if (text.isEmpty()) return

        val wakeMatches = listOf(
            "hey baarish", "hey barish", "hey parish", "hey varish",
            "hi baarish", "hi barish", "a barish", "hey bareesh",
            "hey boris", "baarish", "barish"
        )

        if (wakeMatches.any { text.contains(it) }) {
            triggerWakeUp()
        }
    }

    private fun triggerWakeUp() {
        isWakingUp = true
        stopWakeListening()

        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val isLocked = km.isKeyguardLocked

        if (!isLocked && Settings.canDrawOverlays(this)) {
            mainHandler.post { startOverlayConversation() }
            return
        }

        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            val wakeLock = pm.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "Baarish::WakeLock"
            )
            wakeLock.acquire(5000L)
        } catch (_: Exception) {
        }

        val wakeIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra("WAKE_UP", true)
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, wakeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenNotif = NotificationCompat.Builder(this, CHANNEL_WAKE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Baarish is listening")
            .setContentText("Tap if screen did not open")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pendingIntent, true)
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java).notify(NOTIF_WAKE_ID, fullScreenNotif)

        try {
            startActivity(wakeIntent)
        } catch (_: Exception) {
        }
    }

    private fun startOverlayConversation() {
        val apiKey = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("gemini_key", "") ?: ""
        inOverlayConversation = true
        silenceCount = 0
        showFloatingOrb()

        if (apiKey.isEmpty()) {
            speakInBackground("Please open Baarish and save your Gemini API key in settings.", stopAfter = true)
            return
        }

        mainHandler.postDelayed({
            if (inOverlayConversation) {
                speakInBackground("Yes?", stopAfter = false)
            }
        }, 120)
    }

    private fun speakInBackground(text: String, stopAfter: Boolean) {
        val clean = text.replace("*", "").replace("#", "")
        updateOrbVisual("SPEAKING")

        if (ttsReady) {
            val prefix = if (stopAfter) "BG_BYE_" else "BG_CONT_"
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "$prefix${System.currentTimeMillis()}")
        } else {
            if (stopAfter) finishOverlayConversation() else startBackgroundListening()
        }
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
                                if (silenceCount >= 2) {
                                    inOverlayConversation = false
                                    speakInBackground("Going back to sleep.", stopAfter = true)
                                } else {
                                    speakInBackground("Say that again?", stopAfter = false)
                                }
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> startBackgroundListening()
                            else -> finishOverlayConversation()
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        if (!inOverlayConversation) return
                        val userText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim() ?: ""

                        if (userText.isEmpty()) {
                            silenceCount++
                            if (silenceCount >= 2) {
                                inOverlayConversation = false
                                speakInBackground("Going back to sleep.", stopAfter = true)
                            } else {
                                startBackgroundListening()
                            }
                            return
                        }

                        silenceCount = 0
                        val lower = userText.lowercase()
                        if (lower == "bye" || lower == "goodbye" || lower == "stop" || lower == "exit" ||
                            lower.contains("bye baarish") || lower.contains("that's all")) {
                            inOverlayConversation = false
                            speakInBackground("Okay, call me anytime!", stopAfter = true)
                            return
                        }

                        updateOrbVisual("THINKING")
                        val apiKey = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
                            .getString("gemini_key", "") ?: ""

                        Thread {
                            val reply = geminiHelper.sendMessage(apiKey, userText)
                            mainHandler.post {
                                if (inOverlayConversation) {
                                    speakInBackground(reply, stopAfter = false)
                                }
                            }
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
        endOverlayConversationNow()
        isWakingUp = false
        if (isRunning) startWakeListening()
    }

    private fun endOverlayConversationNow() {
        inOverlayConversation = false
        destroyAndroidRecognizer()
        hideFloatingOrb()
    }

    private fun showFloatingOrb() {
        if (floatingOrb != null || !Settings.canDrawOverlays(this)) return

        val sizePx = (64 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 260
        }

        val orb = TextView(this).apply {
            gravity = Gravity.CENTER
            text = "🎙️"
            textSize = 24f
            setTextColor(Color.WHITE)
            elevation = 14f
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var isDragging = false

        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) isDragging = true
                    if (isDragging) {
                        params.x = initX + dx
                        params.y = initY + dy
                        try { windowManager?.updateViewLayout(orb, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        tts?.stop()
                        finishOverlayConversation()
                    }
                    true
                }
                else -> false
            }
        }

        floatingOrb = orb
        try {
            windowManager?.addView(orb, params)
            updateOrbVisual("LISTENING")
        } catch (_: Exception) {
            floatingOrb = null
        }
    }

    private fun updateOrbVisual(state: String) {
        val orb = floatingOrb ?: return
        mainHandler.post {
            orbAnimator?.cancel()
            val colors: IntArray
            val icon: String
            when (state) {
                "LISTENING" -> {
                    colors = intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#2563EB"))
                    icon = "🎙️"
                }
                "THINKING" -> {
                    colors = intArrayOf(Color.parseColor("#A855F7"), Color.parseColor("#4F46E5"))
                    icon = "✨"
                }
                else -> {
                    colors = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#0284C7"))
                    icon = "🔊"
                }
           
