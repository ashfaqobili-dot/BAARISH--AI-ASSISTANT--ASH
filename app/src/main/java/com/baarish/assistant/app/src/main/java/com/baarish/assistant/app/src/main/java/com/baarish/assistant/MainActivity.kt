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
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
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
            if (inConversation) {
                endConversation("Stopped.")
            } else {
                startConversation(fromWakeWord = false)
            }
        }

        btnSettings.setOnClickListener { showSettingsDialog() }
        btnToggleService.setOnClickListener { toggleBackgroundService() }

        animateOrb("IDLE")
        updateServiceButton()
        requestBasicPermissions()

        val savedKey = prefs.getString("gemini_key", "") ?: ""
        if (savedKey.isEmpty()) {
            addBubble("Welcome! Tap ⚙️ in the top-right to paste your Gemini API key and set permissions.", isUser = false)
        } else {
            addBubble("Hey! Tap the glowing orb or say 'Hey Baarish' whenever you need me.", isUser = false)
        }

        if (intent.getBooleanExtra("WAKE_UP", false)) {
            startConversation(fromWakeWord = true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("WAKE_UP", false)) {
            startConversation(fromWakeWord = true)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val indianEnglish = Locale("en", "IN")
            val res = tts?.setLanguage(indianEnglish)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
            tts?.setSpeechRate(1.12f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        if (inConversation && utteranceId?.startsWith("CONTINUE_") == true) {
                            startListeningForUser()
                        } else if (utteranceId?.startsWith("GOODBYE_") == true) {
                            finishWakeSession()
                        }
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        if (inConversation && utteranceId?.startsWith("CONTINUE_") == true) {
                            startListeningForUser()
                        }
                    }
                }
            })
            ttsReady = true
        }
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

        if (BaarishService.isRunning) {
            startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inConversation = true
        wokenByVoice = fromWakeWord
        silenceCount = 0

        mainHandler.postDelayed({
            if (inConversation) {
                speakAndContinue("Yes?")
            }
        }, 120)
    }

    private fun speakAndContinue(text: String) {
        val clean = text.replace("*", "").replace("#", "")
        addBubble(clean, isUser = false)
        updateStatus("● Speaking", "#34D399")
        tvHint.text = "Tap orb to stop"
        animateOrb("SPEAKING")

        if (ttsReady) {
            val id = "CONTINUE_${System.currentTimeMillis()}"
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
        } else {
            startListeningForUser()
        }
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
                                if (silenceCount >= 2) {
                                    endConversation("Going back to sleep.")
                                } else {
                                    speakAndContinue("Say that again?")
                                }
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> startListeningForUser()
                            else -> endConversation("Mic paused. Tap orb when ready.")
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        if (!inConversation) return
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val userText = matches?.firstOrNull()?.trim() ?: ""
                        if (userText.isEmpty()) {
                            silenceCount++
                            if (silenceCount >= 2) endConversation("Going back to sleep.")
                            else startListeningForUser()
                            return
                        }

                        silenceCount = 0
                        addBubble(userText, isUser = true)

                        val lower = userText.lowercase()
                        if (lower == "bye" || lower == "goodbye" || lower == "stop" || lower == "exit" || lower.contains("bye baarish") || lower.contains("that's all")) {
                            endConversation("Okay, call me anytime!")
                            return
                        }

                        updateStatus("● Thinking", "#C084FC")
                        tvHint.text = "Baarish is thinking..."
                        animateOrb("THINKING")

                        val apiKey = prefs.getString("gemini_key", "") ?: ""
                        Thread {
                            val reply = geminiHelper.sendMessage(apiKey, userText)
                            mainHandler.post {
                                if (inConversation) {
                                    speakAndContinue(reply)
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
            speechRecognizer?.startListening(recIntent)
        }, 80)
    }

    private fun endConversation(goodbyeMessage: String) {
        inConversation = false
        destroyRecognizer()
        addBubble(goodbyeMessage, isUser = false)
        updateStatus("● Ready", "#60A5FA")
        tvHint.text = "Tap orb to talk"
        animateOrb("IDLE")

        if (ttsReady) {
            tts?.speak(goodbyeMessage, TextToSpeech.QUEUE_FLUSH, null, "GOODBYE_${System.currentTimeMillis()}")
        } else {
            finishWakeSession()
        }
    }

    private fun finishWakeSession() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (prefs.getBoolean("service_enabled", false)) {
            val resumeIntent = Intent(this, BaarishService::class.java).apply {
                action = BaarishService.ACTION_RESUME
            }
            ContextCompat.startForegroundService(this, resumeIntent)
        }
        if (wokenByVoice) {
            wokenByVoice = false
            moveTaskToBack(true)
        }
    }

    private fun showSettingsDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(52, 24, 52, 12)
        }
        val input = EditText(this).apply {
            hint = "Paste Gemini API Key here"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("gemini_key", "") ?: "")
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Baarish Settings")
            .setView(container)
            .setPositiveButton("Save Key") { _, _ ->
                val key = input.text.toString().trim()
                prefs.edit().putString("gemini_key", key).apply()
                Toast.makeText(this, "API Key saved!", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Fix Lock/Battery/SMS") { _, _ ->
                runPermissionWizard()
            }
            .setNegativeButton("Clear Chat") { _, _ ->
                chatContainer.removeAllViews()
                geminiHelper.clearHistory()
            }
            .show()
    }

    private fun animateOrb(state: String) {
        mainHandler.post {
            orbAnimator?.cancel()
            val glowColor: Int
            val coreColors: IntArray
            val scaleTarget: Float
            val duration: Long

            when (state) {
                "LISTENING" -> {
                    glowColor = Color.parseColor("#3800E5FF")
                    coreColors = intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#2563EB"))
                    scaleTarget = 1.22f
                    duration = 600L
                    orbInner.text = "🎙️"
                }
                "THINKING" -> {
                    glowColor = Color.parseColor("#38A855F7")
                    coreColors = intArrayOf(Color.parseColor("#A855F7"), Color.parseColor("#4F46E5"))
                    scaleTarget = 1.14f
                    duration = 420L
                    orbInner.text = "✨"
                }
                "SPEAKING" -> {
                    glowColor = Color.parseColor("#3810B981")
                    coreColors = intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#0284C7"))
                    scaleTarget = 1.16f
                    duration = 520L
                    orbInner.text = "🔊"
                }
                else -> {
                    glowColor = Color.parseColor("#223B82F6")
                    coreColors = intArrayOf(Color.parseColor("#2563EB"), Color.parseColor("#1E1B4B"))
                    scaleTarget = 1.06f
                    duration = 1600L
                    orbInner.text = "🎙️"
                }
            }

            orbOuter.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(glowColor)
            }
            orbInner.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, coreColors).apply {
                shape = GradientDrawable.OVAL
            }

            orbAnimator = ObjectAnimator.ofPropertyValuesHolder(
                orbOuter,
                PropertyValuesHolder.ofFloat("scaleX", 1f, scaleTarget),
                PropertyValuesHolder.ofFloat("scaleY", 1f, scaleTarget)
            ).apply {
                this.duration = duration
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        }
    }

    private fun addBubble(text: String, isUser: Boolean) {
        mainHandler.post {
            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 8, 0, 8) }
                gravity = if (isUser) Gravity.END else Gravity.START
            }

            val bubble = TextView(this).apply {
                this.text = text
                textSize = 15f
                setTextColor(Color.parseColor(if (isUser) "#FFFFFF" else "#E2E8F0"))
                setPadding(36, 24, 36, 24)
                maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
                background = GradientDrawable().apply {
                    cornerRadius = 38f
                    setColor(Color.parseColor(if (isUser) "#2563EB" else "#131B2E"))
                }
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
                requestBasicPermissions()
                return
            }
            prefs.edit().putBoolean("service_enabled", true).apply()
            val svcIntent = Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_START }
            ContextCompat.startForegroundService(this, svcIntent)
            updateStatus("● 'Hey Baarish' Active", "#34D399")
        }
        mainHandler.postDelayed({ updateServiceButton() }, 300)
    }

    private fun updateServiceButton() {
        val enabled = BaarishService.isRunning || prefs.getBoolean("service_enabled", false)
        btnToggleService.text = if (enabled) "🎙️ Hey Baarish: ON" else "🎙️ Hey Baarish: OFF"
        btnToggleService.backgroundTintList = android.content.res.ColorStateList.valueOf(
            Color.parseColor(if (enabled) "#065F46" else "#131B2E")
        )
    }

    private fun requestBasicPermissions() {
        val needed = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
    }

    private fun runPermissionWizard() {
        requestBasicPermissions()

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            })
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Turn ON 'Allow display over other apps' for Baarish", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.
