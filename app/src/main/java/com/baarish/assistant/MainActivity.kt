package com.baarish.assistant

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvHint: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var chatContainer: LinearLayout
    private lateinit var orbOuter: View
    private lateinit var orbInner: TextView
    private lateinit var btnSettings: Button
    private lateinit var btnToggleService: Button
    private lateinit var geminiHelper: GeminiHelper
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var orbAnimator: ObjectAnimator? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var inConversation = false
    private var wokenByVoice = false
    private var silenceCount = 0
    private val prefs by lazy { getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvHint = findViewById(R.id.tvHint)
        scrollView = findViewById(R.id.scrollView)
        chatContainer = findViewById(R.id.chatContainer)
        orbOuter = findViewById(R.id.orbOuter)
        orbInner = findViewById(R.id.orbInner)
        btnSettings = findViewById(R.id.btnSettings)
        btnToggleService = findViewById(R.id.btnToggleService)
        geminiHelper = GeminiHelper(this)
        tts = TextToSpeech(this, this)

        orbInner.setOnClickListener {
            if (inConversation) endConversation("Stopped.") else startConversation(false)
        }
        btnSettings.setOnClickListener { showSettingsDialog() }
        btnToggleService.setOnClickListener { toggleBackgroundService() }

        animateOrb("IDLE")
        updateServiceButton()
        requestBasicPermissions()

        val savedKey = prefs.getString("gemini_key", "") ?: ""
        if (savedKey.isEmpty()) addBubble("Welcome! Tap ⚙️ in the top-right to paste your Gemini API key and set permissions.", false)
        else addBubble("Hey! Tap the glowing orb or say 'Hey Baarish' whenever you need me.", false)

        if (intent.getBooleanExtra("WAKE_UP", false)) startConversation(true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("WAKE_UP", false)) startConversation(true)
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
                    if (inConversation && utteranceId?.startsWith("CONTINUE_") == true) startListeningForUser()
                    else if (utteranceId?.startsWith("GOODBYE_") == true) finishWakeSession()
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post { if (inConversation && utteranceId?.startsWith("CONTINUE_") == true) startListeningForUser() }
            }
        })
        ttsReady = true
    }

    private fun startConversation(fromWakeWord: Boolean) {
        val apiKey = prefs.getString("gemini_key", "") ?: ""
        if (apiKey.isEmpty()) {
            showSettingsDialog()
            Toast.makeText(this, "Paste your Gemini API key first", Toast.LENGTH_LONG).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestBasicPermissions()
            return
        }
        getSystemService(NotificationManager::class.java).cancel(102)
        if (BaarishService.isRunning) startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inConversation = true
        wokenByVoice = fromWakeWord
        silenceCount = 0
        mainHandler.postDelayed({ if (inConversation) speakAndContinue("Yes?") }, 120)
    }

    private fun speakAndContinue(text: String) {
        val clean = text.replace("*", "").replace("#", "")
        addBubble(clean, false)
        updateStatus("● Speaking", "#34D399")
        tvHint.text = "Tap orb to stop"
        animateOrb("SPEAKING")
        if (ttsReady) tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "CONTINUE_${System.currentTimeMillis()}")
        else startListeningForUser()
    }

    private fun startListeningForUser() {
        if (!inConversation) return
        updateStatus("● Listening", "#22D3EE")
        tvHint.text = "Listening... speak naturally"
        animateOrb("LISTENING")
        destroyRecognizer()
        mainHandler.postDelayed({
            if (!inConversation) return@postDelayed
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        updateStatus("● Thinking", "#C084FC")
                        tvHint.text = "Getting answer..."
                        animateOrb("THINKING")
                    }
                    override fun onError(error: Int) {
                        if (!inConversation) return
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                silenceCount++
                                if (silenceCount >= 2) endConversation("Going back to sleep.") else speakAndContinue("Say that again?")
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> startListeningForUser()
                            else -> endConversation("Mic paused. Tap orb when ready.")
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        if (!inConversation) return
                        val userText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
                        if (userText.isEmpty()) {
                            silenceCount++
                            if (silenceCount >= 2) endConversation("Going back to sleep.") else startListeningForUser()
                            return
                        }
                        silenceCount = 0
                        addBubble(userText, true)
                        val lower = userText.lowercase()
                        if (lower in listOf("bye", "goodbye", "stop", "exit") || lower.contains("bye baarish") || lower.contains("that's all")) {
                            endConversation("Okay, call me anytime!")
                            return
                        }
                        updateStatus("● Thinking", "#C084FC")
                        tvHint.text = "Baarish is thinking..."
                        animateOrb("THINKING")
                        val apiKey = prefs.getString("gemini_key", "") ?: ""
                        Thread {
                            val reply = geminiHelper.sendMessage(apiKey, userText)
                            mainHandler.post { if (inConversation) speakAndContinue(reply) }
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
            speechRecognizer?.startListening(recIntent)
        }, 80)
    }

    private fun endConversation(goodbyeMessage: String) {
        inConversation = false
        destroyRecognizer()
        addBubble(goodbyeMessage, false)
        updateStatus("● Ready", "#60A5FA")
        tvHint.text = "Tap orb to talk"
        animateOrb("IDLE")
        if (ttsReady) tts?.speak(goodbyeMessage, TextToSpeech.QUEUE_FLUSH, null, "GOODBYE_${System.currentTimeMillis()}")
        else finishWakeSession()
    }

    private fun finishWakeSession() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (prefs.getBoolean("service_enabled", false)) {
            ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME })
        }
        if (wokenByVoice) {
            wokenByVoice = false
            moveTaskToBack(true)
        }
    }

    private fun showSettingsDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(52, 24, 52, 12) }
        val input = EditText(this).apply {
            hint = "Paste Gemini API Key here"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("gemini_key", "") ?: "")
        }
        box.addView(input)
        AlertDialog.Builder(this).setTitle("Baarish Settings").setView(box)
            .setPositiveButton("Save Key") { _, _ ->
                prefs.edit().putString("gemini_key", input.text.toString().trim()).apply()
                Toast.makeText(this, "API Key saved!", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Fix Lock/Battery/SMS") { _, _ -> runPermissionWizard() }
            .setNegativeButton("Clear Chat") { _, _ -> chatContainer.removeAllViews(); geminiHelper.clearHistory() }
            .show()
    }

    private fun animateOrb(state: String) {
        mainHandler.post {
            orbAnimator?.cancel()
            val glow: Int
            val core: IntArray
            val scale: Float
            val dur: Long
            when (state) {
                "LISTENING" -> { glow = Color.parseColor("#3800E5FF"); core = intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#2563EB")); scale = 1.22f; dur = 600L; orbInner.text = "🎙️" }
                "THINKING" -> { glow = Color.parseColor("#38A855F7"); core = intArrayOf(Color.parseColor("#A855F7"), Color.parseColor("#4F46E5")); scale = 1.14f; dur = 420L; orbInner.text = "✨" }
                "SPEAKING" -> { glow = Color.parseColor("#3810B981"); core = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#0284C7")); scale = 1.16f; dur = 520L; orbInner.text = "🔊" }
                else -> { glow = Color.parseColor("#223B82F6"); core = intArrayOf(Color.parseColor("#2563EB"), Color.parseColor("#1E1B4B")); scale = 1.06f; dur = 1600L; orbInner.text = "🎙️" }
            }
            orbOuter.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(glow) }
            orbInner.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, core).apply { shape = GradientDrawable.OVAL }
            orbAnimator = ObjectAnimator.ofPropertyValuesHolder(orbOuter, PropertyValuesHolder.ofFloat("scaleX", 1f, scale), PropertyValuesHolder.ofFloat("scaleY", 1f, scale)).apply {
                duration = dur; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start()
            }
        }
    }

    private fun addBubble(text: String, isUser: Boolean) {
        mainHandler.post {
            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 8, 0, 8) }
                gravity = if (isUser) Gravity.END else Gravity.START
            }
            val bubble = TextView(this).apply {
                this.text = text; textSize = 15f
                setTextColor(Color.parseColor(if (isUser) "#FFFFFF" else "#E2E8F0"))
                setPadding(36, 24, 36, 24)
                maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
                background = GradientDrawable().apply { cornerRadius = 38f; setColor(Color.parseColor(if (isUser) "#2563EB" else "#131B2E")) }
            }
            row.addView(bubble)
            chatContainer.addView(row)
            scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun toggleBackgroundService() {
        if (BaarishService.isRunning) {
            prefs.edit().putBoolean("service_enabled", false).apply()
            startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_STOP })
            updateStatus("● Ready", "#60A5FA")
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestBasicPermissions(); return
            }
            prefs.edit().putBoolean("service_enabled", true).apply()
            ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_START })
            updateStatus("● 'Hey Baarish' Active", "#34D399")
        }
        mainHandler.postDelayed({ updateServiceButton() }, 300)
    }

    private fun updateServiceButton() {
        val on = BaarishService.isRunning || prefs.getBoolean("service_enabled", false)
        btnToggleService.text = if (on) "🎙️ Hey Baarish: ON" else "🎙️ Hey Baarish: OFF"
        btnToggleService.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (on) "#065F46" else "#131B2E"))
    }

    private fun requestBasicPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
    }

    private fun runPermissionWizard() {
        requestBasicPermissions()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:$packageName") }); return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Turn ON 'Allow display over other apps' for Baarish", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply { data = Uri.parse("package:$packageName") }); return
        }
        AlertDialog.Builder(this).setTitle("Final Android 16 Setup (For SMS)")
            .setMessage("Battery & Overlay are ON!\n\nTo allow SMS on Android 16:\nTap 'Open App Info' -> tap the 3 dots (top-right) -> tap 'Allow restricted settings'.")
            .setPositiveButton("Open App Info") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$packageName") })
            }
            .setNegativeButton("Done", null).show()
    }

    private fun destroyRecognizer() {
        try { speechRecognizer?.destroy() } catch (_: Exception) {} finally { speechRecognizer = null }
    }

    private fun updateStatus(msg: String, colorHex: String) {
        mainHandler.post { tvStatus.text = msg; tvStatus.setTextColor(Color.parseColor(colorHex)) }
    }

    override fun onDestroy() {
        orbAnimator?.cancel(); destroyRecognizer(); tts?.shutdown(); super.onDestroy()
    }
}
