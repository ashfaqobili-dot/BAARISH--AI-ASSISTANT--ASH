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
import android.speech.tts.Voice
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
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
    private lateinit var etChat: EditText
    private lateinit var btnSend: Button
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
        etChat = findViewById(R.id.etChat)
        btnSend = findViewById(R.id.btnSend)
        orbOuter = findViewById(R.id.orbOuter)
        orbInner = findViewById(R.id.orbInner)
        btnSettings = findViewById(R.id.btnSettings)
        btnToggleService = findViewById(R.id.btnToggleService)
        geminiHelper = GeminiHelper(this)
        tts = TextToSpeech(this, this)

        btnSend.setOnClickListener { sendTypedMessage() }
        orbInner.setOnClickListener { if (inConversation) endConversation("Stopped.") else startConversation(false) }
        btnSettings.setOnClickListener { showSettingsDialog() }
        btnToggleService.setOnClickListener { toggleBackgroundService() }

        animateOrb("IDLE")
        updateServiceButton()
        requestBasicPermissions()

        val savedKey = prefs.getString("gemini_key", "") ?: ""
        if (savedKey.isEmpty()) addBubble("Welcome! Tap ⚙️ to save your Gemini API key & choose my voice.", false)
        else addBubble("Hey! Type a message, tap the orb, or say 'Hey Baarish'.", false)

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
        applySavedVoice()
        tts?.setSpeechRate(1.1f)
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

    private fun applySavedVoice() {
        val savedName = prefs.getString("tts_voice_name", null) ?: return
        val match = tts?.voices?.firstOrNull { it.name == savedName }
        if (match != null) tts?.voice = match
    }

    private fun sendTypedMessage() {
        val text = etChat.text.toString().trim()
        if (text.isEmpty()) return
        val apiKey = prefs.getString("gemini_key", "") ?: ""
        if (apiKey.isEmpty()) {
            showSettingsDialog()
            Toast.makeText(this, "Save your Gemini API key first", Toast.LENGTH_SHORT).show()
            return
        }
        etChat.setText("")
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(etChat.windowToken, 0)
        addBubble(text, true)
        updateStatus("● Thinking", "#C084FC")
        animateOrb("THINKING")
        Thread {
            val reply = geminiHelper.sendMessage(apiKey, text).replace("*", "").replace("#", "")
            mainHandler.post {
                addBubble(reply, false)
                if (!inConversation) {
                    updateStatus("● Ready", "#60A5FA")
                    animateOrb("IDLE")
                }
            }
        }.start()
    }

    private fun startConversation(fromWakeWord: Boolean) {
        val apiKey = prefs.getString("gemini_key", "") ?: ""
        if (apiKey.isEmpty()) {
            showSettingsDialog()
            Toast.makeText(this, "Paste your Gemini API key first", Toast.LENGTH_LONG).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestBasicPermissions(); return
        }
        getSystemService(NotificationManager::class.java).cancel(102)
        if (BaarishService.isRunning) startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inConversation = true; wokenByVoice = fromWakeWord; silenceCount = 0
        mainHandler.postDelayed({ if (inConversation) speakAndContinue("Yes?") }, 120)
    }

    private fun speakAndContinue(text: String) {
        val clean = text.replace("*", "").replace("#", "")
        addBubble(clean, false)
        updateStatus("● Speaking", "#34D399")
        tvHint.text = "Tap orb to stop"
        animateOrb("SPEAKING")
        applySavedVoice()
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
                    override fun onEndOfSpeech() { updateStatus("● Thinking", "#C084FC"); animateOrb("THINKING") }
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
                            silenceCount++; if (silenceCount >= 2) endConversation("Going back to sleep.") else startListeningForUser(); return
                        }
                        silenceCount = 0
                        addBubble(userText, true)
                        val lower = userText.lowercase()
                        if (lower in listOf("bye", "goodbye", "stop", "exit") || lower.contains("bye baarish") || lower.contains("that's all")) {
                            endConversation("Okay, call me anytime!"); return
                        }
                        updateStatus("● Thinking", "#C084FC"); animateOrb("THINKING")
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
        inConversation = false; destroyRecognizer()
        addBubble(goodbyeMessage, false); updateStatus("● Ready", "#60A5FA")
        tvHint.text = "Tap orb to talk or type above"; animateOrb("IDLE")
        applySavedVoice()
        if (ttsReady) tts?.speak(goodbyeMessage, TextToSpeech.QUEUE_FLUSH, null, "GOODBYE_${System.currentTimeMillis()}")
        else finishWakeSession()
    }

    private fun finishWakeSession() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (prefs.getBoolean("service_enabled", false)) {
            ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME })
        }
        if (wokenByVoice) { wokenByVoice = false; moveTaskToBack(true) }
    }

    private fun showSettingsDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(52, 24, 52, 12) }
        val input = EditText(this).apply {
            hint = "Paste Gemini API Key here"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("gemini_key", "") ?: "")
        }
        val btnVoice = Button(this).apply { text = "🗣️ Choose Baarish's Voice" }
        val btnFix = Button(this).apply { text = "🔧 Fix Lock / Battery / SMS" }
        box.addView(input); box.addView(btnVoice); box.addView(btnFix)

        val dlg = AlertDialog.Builder(this).setTitle("Baarish Settings").setView(box)
            .setPositiveButton("Save Key") { _, _ ->
                prefs.edit().putString("gemini_key", input.text.toString().trim()).apply()
                Toast.makeText(this, "API Key saved!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Clear Chat") { _, _ -> chatContainer.removeAllViews(); geminiHelper.clearHistory() }
            .setNeutralButton("Close", null).create()

        btnVoice.setOnClickListener { dlg.dismiss(); showVoicePickerDialog() }
        btnFix.setOnClickListener { dlg.dismiss(); runPermissionWizard() }
        dlg.show()
    }

    private fun showVoicePickerDialog() {
        val voices = tts?.voices?.filter { it.locale.language == "en" || it.locale.language == "hi" }
            ?.sortedWith(compareBy({ it.locale.country != "IN" }, { it.locale.language }, { it.isNetworkConnectionRequired }, { it.name }))
            ?: emptyList()
        if (voices.isEmpty()) {
            Toast.makeText(this, "No extra voices found on this phone yet.", Toast.LENGTH_SHORT).show()
            return
        }
        val savedName = prefs.getString("tts_voice_name", "")
        var selectedIdx = voices.indexOfFirst { it.name == savedName }.coerceAtLeast(0)
        val labels = voices.mapIndexed { i, v ->
            val tag = when {
                v.locale.language == "hi" -> "🇮🇳 Hindi"
                v.locale.country == "IN" -> "🇮🇳 Indian English"
                v.locale.country == "GB" -> "🇬🇧 UK English"
                else -> "🇺🇸 US English"
            }
            "$tag • Voice ${i + 1}${if (v.isNetworkConnectionRequired) " (HD)" else ""}"
        }.toTypedArray()

        AlertDialog.Builder(this).setTitle("Tap a Voice to Preview")
            .setSingleChoiceItems(labels, selectedIdx) { _, which ->
                selectedIdx = which
                tts?.voice = voices[which]
                tts?.speak("Hello! I am Baarish, your personal assistant.", TextToSpeech.QUEUE_FLUSH, null, "PREVIEW")
            }
            .setPositiveButton("Use This Voice") { _, _ ->
                val chosen: Voice = voices[selectedIdx]
                prefs.edit().putString("tts_voice_name", chosen.name).apply()
                tts?.voice = chosen
                Toast.makeText(this, "Voice saved!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel") { _, _ -> applySavedVoice() }
            .show()
    }

    private fun animateOrb(state: String) {
        mainHandler.post {
            orbAnimator?.cancel()
            val glow: Int; val core: IntArray; val scale: Float; val dur: Long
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
                setPadding(36, 22, 36, 22)
                maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
                background = GradientDrawable().apply { cornerRadius = 36f; setColor(Color.parseColor(if (isUser) "#2563EB" else "#131B2E")) }
            }
            row.addView(bubble); chatContainer.addView(row)
            scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun toggleBackgroundService() {
        if (BaarishService.isRunning) {
            prefs.edit().putBoolean("service_enabled", false).apply()
            startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_STOP })
            updateStatus("● Ready", "#60A5FA")
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestBasicPermissions(); return }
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
    if (missing.isNotEmpty()) {
        ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1001)
    }
    }
        private fun updateStatus(text: String, colorHex: String) {
        mainHandler.post {
            tvStatus.text = text
            tvStatus.setTextColor(Color.parseColor(colorHex))
        }
    }

    private fun destroyRecognizer() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {}
            speechRecognizer = null
        }
    }

    private fun runPermissionWizard() {
        requestBasicPermissions()
    }
}

