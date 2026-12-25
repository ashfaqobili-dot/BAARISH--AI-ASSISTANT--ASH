package com.baarish.assistant

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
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
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Calendar
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var geminiHelper: GeminiHelper
    private lateinit var voiceEngine: VoiceEngine
    private var speechRecognizer: SpeechRecognizer? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }

    private var pageLoaded = false
    private var pendingWakeUp = false
    private var inConversation = false
    private var wokenByVoice = false
    private var isMuted = false
    private var silenceCount = 0
    private var lastRmsTime = 0L

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        Thread {
            val b64 = encodeResizedImage(uri)
            if (b64 != null) callJs("window.onPhotoSelected(${JSONObject.quote(b64)}, 'image/jpeg')")
            else mainHandler.post { Toast.makeText(this, "Could not load image", Toast.LENGTH_SHORT).show() }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else { @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON) }
        setContentView(R.layout.activity_main)

        geminiHelper = GeminiHelper(this)
        voiceEngine = VoiceEngine(this).apply {
            onSpeechWord = { callJs("window.onMouthPulse && window.onMouthPulse()") }
            onBargeIn = { if (inConversation && !isMuted) { playChime(); startListeningForUser() } }
        }
        webView = findViewById(R.id.webView)
        setupWebView()
        requestBasicPermissions()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (inConversation) endConversation("Stopped.") else finish() }
        })

        if (intent.getBooleanExtra("WAKE_UP", false)) pendingWakeUp = true
        if (getActiveKey().isEmpty() && !pendingWakeUp) startActivity(Intent(this, ConnectActivity::class.java))
    }

    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#030612"))
        webView.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = true }
        webView.addJavascriptInterface(BaarishBridge(), "BaarishBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageLoaded = true; callJs("window.onNativeStateSync && window.onNativeStateSync()")
                if (pendingWakeUp) { pendingWakeUp = false; startConversation(true) }
            }
        }
        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun encodeResizedImage(uri: Uri): String? {
        return try {
            val raw = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
            val maxDim = max(raw.width, raw.height)
            val bmp = if (maxDim > 1024) {
                val s = 1024f / maxDim
                Bitmap.createScaledBitmap(raw, (raw.width * s).toInt().coerceAtLeast(1), (raw.height * s).toInt().coerceAtLeast(1), true)
            } else raw
            val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
            if (bmp != raw) bmp.recycle(); raw.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) { null }
    }

    override fun onResume() { super.onResume(); if (pageLoaded) callJs("window.onNativeStateSync && window.onNativeStateSync()") }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (intent.getBooleanExtra("WAKE_UP", false)) { if (pageLoaded) startConversation(true) else pendingWakeUp = true }
    }

    private fun getActiveKey(): String {
        val prov = prefs.getString("active_provider", "gemini") ?: "gemini"
        return prefs.getString("key_$prov", null)?.takeIf { it.isNotEmpty() } ?: (prefs.getString("gemini_key", "") ?: "")
    }

    private fun callJs(script: String) { mainHandler.post { if (pageLoaded) webView.evaluateJavascript(script, null) } }
    private fun playChime() { try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60).startTone(ToneGenerator.TONE_PROP_ACK, 80) } catch (_: Exception) {} }

    private fun getGreeting(): String {
        val lang = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
        val gender = prefs.getString("voice_gender", "female") ?: "female"
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val tod = when { hr < 12 -> "Good morning"; hr < 17 -> "Good afternoon"; else -> "Good evening" }
        return when {
            lang.startsWith("te") -> "చెప్పు బంగారం"
            lang.startsWith("hi") -> if (gender == "male") "बोलिए जी" else "बोलिए जान"
            else -> if (gender == "male") "$tod sir" else "$tod, tell me darling"
        }
    }

    private fun startConversation(fromWakeWord: Boolean) {
        if (getActiveKey().isEmpty()) { startActivity(Intent(this, ConnectActivity::class.java)); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestBasicPermissions(); return }
        getSystemService(NotificationManager::class.java).cancel(102)
        if (BaarishService.isRunning) startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inConversation = true; wokenByVoice = fromWakeWord; isMuted = false; silenceCount = 0
        if (fromWakeWord) callJs("document.getElementById('voiceOverlay').classList.remove('hidden'); inVoiceOverlay = true; setState('SPEAKING');")
        callJs("window.onEmotionChange('CARING'); window.onAiStateChange('SPEAKING');")
        voiceEngine.speak(getGreeting(), allowBargeIn = false) { if (inConversation && !isMuted) startListeningForUser() }
    }

    private fun speakAndContinue(text: String, userText: String = "") {
        val clean = text.replace("*", "").replace("#", "")
        val emo = GeminiHelper.detectEmotion("$userText $clean")
        callJs("window.onEmotionChange(${JSONObject.quote(emo)}); window.onAiStateChange('SPEAKING'); window.onAiReply(${JSONObject.quote(clean)}, true);")
        voiceEngine.speak(clean, allowBargeIn = true) { if (inConversation && !isMuted) startListeningForUser() }
    }

    private fun startListeningForUser() {
        if (!inConversation || isMuted) return
        callJs("window.onAiStateChange('LISTENING')"); destroyRecognizer()
        mainHandler.postDelayed({
            if (!inConversation || isMuted) return@postDelayed
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(e: Int, p: Bundle?) {}
                    override fun onRmsChanged(rmsdB: Float) {
                        val now = System.currentTimeMillis()
                        if (now - lastRmsTime > 70) { lastRmsTime = now; callJs("window.onAudioRms(${((rmsdB + 2f) / 12f).coerceIn(0.1f, 1.0f)})") }
                    }
                    override fun onEndOfSpeech() { callJs("window.onAiStateChange('THINKING')") }
                    override fun onError(err: Int) {
                        if (!inConversation || isMuted) return
                        when (err) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                silenceCount++; if (silenceCount >= 2) endConversation("Going back to sleep.") else { playChime(); startListeningForUser() }
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> startListeningForUser()
                            else -> endConversation("Mic paused.")
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        if (!inConversation) return
                        val u = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
                        if (u.isEmpty()) { silenceCount++; if (silenceCount >= 2) endConversation("Going back to sleep.") else startListeningForUser(); return }
                        silenceCount = 0; val emo = GeminiHelper.detectEmotion(u)
                        callJs("window.onEmotionChange(${JSONObject.quote(emo)}); window.onVoiceRecognized(${JSONObject.quote(u)});")
                        val l = u.lowercase()
                        if (l in listOf("bye", "goodbye", "stop", "exit") || l.contains("bye baarish") || l.contains("that's all")) { endConversation("Okay, call me anytime!"); return }
                        callJs("window.onAiStateChange('THINKING')")
                        val key = getActiveKey()
                        Thread { val r = geminiHelper.sendMessage(key, u); mainHandler.post { if (inConversation) speakAndContinue(r, u) } }.start()
                    }
                })
            }
            val lang = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
            val ri = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang); putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 750L); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
            }
            speechRecognizer?.startListening(ri)
        }, 100)
    }

    private fun endConversation(byeMsg: String) {
        inConversation = false; destroyRecognizer()
        callJs("window.onAiReply(${JSONObject.quote(byeMsg)}, true); window.onVoiceClosed();")
        voiceEngine.speak(byeMsg, allowBargeIn = false) { finishWakeSession() }
    }

    private fun finishWakeSession() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (prefs.getBoolean("service_enabled", false)) ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME })
        if (wokenByVoice) { wokenByVoice = false; moveTaskToBack(true) }
    }

    private fun toggleBackgroundService() {
        if (BaarishService.isRunning) {
            prefs.edit().putBoolean("service_enabled", false).apply()
            startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_STOP })
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestBasicPermissions(); return }
            prefs.edit().putBoolean("service_enabled", true).apply()
            ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_START })
        }
        mainHandler.postDelayed({ callJs("window.onNativeStateSync && window.onNativeStateSync()") }, 350)
    }

    private fun openAccessibilitySetup() {
        AlertDialog.Builder(this).setTitle("Enable Finger Control")
            .setMessage("Tap 'Baarish Screen Control' and turn it ON.\n\nIf Android 16 says 'Restricted setting': open Lock-Screen/Battery/SMS -> Open App Info -> 3 dots -> Allow restricted settings first!")
            .setPositiveButton("Open Accessibility") { _, _ -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun runPermissionWizard() {
        requestBasicPermissions()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:$packageName") }); return }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Turn ON 'Allow display over other apps' for Baarish", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply { data = Uri.parse("package:$packageName") }); return
        }
        if (!Settings.System.canWrite(this)) {
            Toast.makeText(this, "Turn ON 'Modify system settings' for Brightness control", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:$packageName") }); return
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            Toast.makeText(this, "Allow 'Do Not Disturb access' for Silent & DND mode", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !nm.canUseFullScreenIntent()) {
            Toast.makeText(this, "Turn ON 'Full screen notifications' so Baarish wakes locked screen!", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply { data = Uri.parse("package:$packageName") }); return
        }
        AlertDialog.Builder(this).setTitle("Final Android 16 Setup")
            .setMessage("Battery, Overlay, Brightness, DND & Lock-Screen Wake are ON!\n\nTo allow SMS & Finger Control:\nTap 'Open App Info' -> 3 dots (top-right) -> 'Allow restricted settings'.")
            .setPositiveButton("Open App Info") { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$packageName") }) }
            .setNegativeButton("Done", null).show()
    }

    private fun requestBasicPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) needed.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
    }

    private fun destroyRecognizer() { try { speechRecognizer?.destroy() } catch (_: Exception) {} finally { speechRecognizer = null } }
    override fun onDestroy() { destroyRecognizer(); voiceEngine.shutdown(); super.onDestroy() }

    inner class BaarishBridge {
        @JavascriptInterface fun sendChat(text: String) {
            val key = getActiveKey()
            if (key.isEmpty()) { mainHandler.post { startActivity(Intent(this@MainActivity, ConnectActivity::class.java)) }; return }
            Thread {
                val r = geminiHelper.sendMessage(key, text)
                val emo = GeminiHelper.detectEmotion("$text $r")
                callJs("window.onEmotionChange(${JSONObject.quote(emo)}); window.onAiReply(${JSONObject.quote(r)}, false); window.onAiStateChange('SPEAKING');")
                mainHandler.post { voiceEngine.speak(r, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } }
            }.start()
        }
        @JavascriptInterface fun sendImageChat(text: String, b64: String, mime: String) {
            val key = getActiveKey()
            if (key.isEmpty()) { mainHandler.post { startActivity(Intent(this@MainActivity, ConnectActivity::class.java)) }; return }
            Thread {
                val r = geminiHelper.sendImageMessage(key, text, b64, mime)
                val emo = GeminiHelper.detectEmotion("$text $r")
                callJs("window.onEmotionChange(${JSONObject.quote(emo)}); window.onAiReply(${JSONObject.quote(r)}, false); window.onAiStateChange('SPEAKING');")
                mainHandler.post { voiceEngine.speak(r, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } }
            }.start()
        }
        @JavascriptInterface fun pickImage() = mainHandler.post { pickImageLauncher.launch("image/*") }
        @JavascriptInterface fun startVoiceMode() = mainHandler.post { startConversation(false) }
        @JavascriptInterface fun stopVoiceMode() = mainHandler.post {
            inConversation = false; destroyRecognizer(); voiceEngine.stop(); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (prefs.getBoolean("service_enabled", false)) ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME })
        }
        @JavascriptInterface fun setVoiceMuted(muted: Boolean) = mainHandler.post {
            isMuted = muted
            if (muted) { destroyRecognizer(); voiceEngine.stop(); callJs("window.onAiStateChange('IDLE')") }
            else if (inConversation) startListeningForUser()
        }
        @JavascriptInterface fun speakText(text: String) = mainHandler.post { voiceEngine.speak(text, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } }
        @JavascriptInterface fun copyText(text: String) = mainHandler.post { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Baarish", text)) }
        @JavascriptInterface fun toggleWakeService() = mainHandler.post { toggleBackgroundService() }
        @JavascriptInterface fun openConnect() = mainHandler.post { startActivity(Intent(this@MainActivity, ConnectActivity::class.java)) }
        @JavascriptInterface fun openAccessibility() = mainHandler
