package com.baarish.assistant

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvTranscript: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var etApiKey: EditText
    private lateinit var btnSaveKey: Button
    private lateinit var btnTalkNow: Button
    private lateinit var btnToggleService: Button
    private lateinit var btnPermissions: Button

    private lateinit var geminiHelper: GeminiHelper
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null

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
        tvTranscript = findViewById(R.id.tvTranscript)
        scrollView = findViewById(R.id.scrollView)
        etApiKey = findViewById(R.id.etApiKey)
        btnSaveKey = findViewById(R.id.btnSaveKey)
        btnTalkNow = findViewById(R.id.btnTalkNow)
        btnToggleService = findViewById(R.id.btnToggleService)
        btnPermissions = findViewById(R.id.btnPermissions)

        geminiHelper = GeminiHelper(this)
        tts = TextToSpeech(this, this)

        val savedKey = prefs.getString("gemini_key", "") ?: ""
        etApiKey.setText(savedKey)

        btnSaveKey.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, "Please paste your Gemini API key", Toast.LENGTH_SHORT).show()
            } else {
                prefs.edit().putString("gemini_key", key).apply()
                Toast.makeText(this, "API Key saved!", Toast.LENGTH_SHORT).show()
                updateStatus("API key saved! Tap 'Start Hey Baarish' or 'Talk Now'.")
            }
        }

        btnTalkNow.setOnClickListener {
            if (inConversation) {
                endConversation("Conversation stopped.")
            } else {
                startConversation(fromWakeWord = false)
            }
        }

        btnToggleService.setOnClickListener {
            toggleBackgroundService()
        }

        btnPermissions.setOnClickListener {
            runPermissionWizard()
        }

        updateServiceButton()
        requestBasicPermissions()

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
            tts?.setSpeechRate(1.05f)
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
            updateStatus("Please paste and save your Gemini API key first!")
            Toast.makeText(this, "Save your Gemini API key first", Toast.LENGTH_LONG).show()
            return
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestBasicPermissions()
            return
        }

        // Clear wake notification if present
        getSystemService(NotificationManager::class.java).cancel(102)

        // Ensure background Vosk stops holding the microphone
        if (BaarishService.isRunning) {
            startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inConversation = true
        wokenByVoice = fromWakeWord
        silenceCount = 0
        btnTalkNow.text = "Stop Talking"

        if (fromWakeWord) {
            appendTranscript("🌧️ [Woke up to 'Hey Baarish']")
        }

        mainHandler.postDelayed({
            if (inConversation) {
                speakAndContinue("Yes, I'm listening.")
            }
        }, 350)
    }

    private fun speakAndContinue(text: String) {
        val clean = text.replace("*", "").replace("#", "")
        appendTranscript("Baarish: $clean")
        updateStatus("Baarish is speaking...")

        if (ttsReady) {
            val id = "CONTINUE_${System.currentTimeMillis()}"
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
        } else {
            startListeningForUser()
        }
    }

    private fun startListeningForUser() {
        if (!inConversation) return
        updateStatus("🎤 Listening to you... (speak naturally)")

        destroyRecognizer()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    updateStatus("Thinking...")
                }

                override fun onError(error: Int) {
                    if (!inConversation) return
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        silenceCount++
                        if (silenceCount >= 2) {
                            endConversation("Going back to sleep. Say Hey Baarish anytime.")
                        } else {
                            speakAndContinue("I didn't catch that. Say that again?")
                        }
                    } else {
                        endConversation("Mic paused. Call Hey Baarish again.")
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (!inConversation) return
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val userText = matches?.firstOrNull()?.trim() ?: ""
                    if (userText.isEmpty()) {
                        silenceCount++
                        if (silenceCount >= 2) {
                            endConversation("Going back to sleep.")
                        } else {
                            startListeningForUser()
                        }
                        return
                    }

                    silenceCount = 0
                    appendTranscript("You: $userText")

                    val lower = userText.lowercase()
                    if (lower == "bye" || lower == "goodbye" || lower == "stop" || lower == "exit" || lower.contains("bye baarish") || lower.contains("that's all")) {
                        endConversation("Okay, call me anytime!")
                        return
                    }

                    updateStatus("Asking Gemini...")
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
        }
        speechRecognizer?.startListening(recIntent)
    }

    private fun endConversation(goodbyeMessage: String) {
        inConversation = false
        destroyRecognizer()
        btnTalkNow.text = "Talk to Baarish Now"
        appendTranscript("Baarish: $goodbyeMessage")
        updateStatus("Ready")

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

    private fun toggleBackgroundService() {
        if (BaarishService.isRunning) {
            prefs.edit().putBoolean("service_enabled", false).apply()
            startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_STOP })
            updateStatus("Background 'Hey Baarish' stopped.")
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestBasicPermissions()
                return
            }
            prefs.edit().putBoolean("service_enabled", true).apply()
            val svcIntent = Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_START }
            ContextCompat.startForegroundService(this, svcIntent)
            updateStatus("Background 'Hey Baarish' is ACTIVE! Try locking your screen.")
        }
        mainHandler.postDelayed({ updateServiceButton() }, 300)
    }

    private fun updateServiceButton() {
        val enabled = BaarishService.isRunning || prefs.getBoolean("service_enabled", false)
        btnToggleService.text = if (enabled) "Stop 'Hey Baarish'" else "Start 'Hey Baarish'"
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
            val batIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(batIntent)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            Toast.makeText(this, "Turn ON 'Allow display over other apps' for Baarish", Toast.LENGTH_LONG).show()
            startActivity(overlayIntent)
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Final Android 16 Setup (For SMS)")
            .setMessage(
                "1. Battery & Overlay are ON!\n" +
                "2. To let Baarish send SMS on Android 16:\n" +
                "Tap 'Open App Info' below -> tap the 3 dots (top-right) -> tap 'Allow restricted settings'."
            )
            .setPositiveButton("Open App Info") { _, _ ->
                val infoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(infoIntent)
            }
            .setNegativeButton("Done", null)
            .show()
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    private fun updateStatus(msg: String) {
        mainHandler.post { tvStatus.text = "Status: $msg" }
    }

    private fun appendTranscript(line: String) {
        mainHandler.post {
            val current = tvTranscript.text.toString()
            val updated = if (current == "Conversation will appear here...") line else "$current\n\n$line"
            tvTranscript.text = updated
            scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    override fun onDestroy() {
        destroyRecognizer()
        tts?.shutdown()
        super.onDestroy()
    }
}
