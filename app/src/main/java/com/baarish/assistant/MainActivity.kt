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
import android.text.InputType
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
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
    private var pendingReminder: String? = null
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

        pendingReminder = intent.getStringExtra("spoken_reminder")
        if (intent.getBooleanExtra("WAKE_UP", false)) pendingWakeUp = true
        if (getActiveKey().isEmpty() && !pendingWakeUp && pendingReminder == null) startActivity(Intent(this, ConnectActivity::class.java))
    }

    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#030612"))
        webView.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = true }
        webView.addJavascriptInterface(BaarishBridge(), "BaarishBridge")
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageLoaded = true
                callJs("window.onNativeStateSync && window.onNativeStateSync()")
                injectExtraSettingsButtons()
                val rem = pendingReminder
                if (!rem.isNullOrBlank()) {
                    pendingReminder = null
                    pendingWakeUp = false
                    startReminderConversation(rem)
                } else if (pendingWakeUp) {
                    pendingWakeUp = false
                    startConversation(true)
                }
            }
        }
        webView.loadUrl("file:///android_asset/index.html")
    }

    private fun injectExtraSettingsButtons() {
        val js = """
            (function(){
              if (document.getElementById('bExtraTools')) return;
              var host = document.getElementById('settingsSheet') || document.getElementById('settingsModal') || document.querySelector('.settings-body') || document.body;
              var box = document.createElement('div');
              box.id = 'bExtraTools';
              box.style.cssText = 'display:flex;gap:8px;padding:10px 14px;flex-wrap:wrap;justify-content:center;position:fixed;bottom:76px;right:10px;z-index:99;';
              var b1 = document.createElement('button');
              b1.textContent = '⚡ Speed Dial';
              b1.style.cssText = 'padding:7px 12px;border-radius:99px;border:1px solid rgba(56,189,248,0.45);background:rgba(15,23,42,0.88);color:#7dd3fc;font-size:11px;font-weight:600;';
              b1.onclick = function(){ window.BaarishBridge && window.BaarishBridge.openSpeedDialManager(); };
              var b2 = document.createElement('button');
              b2.textContent = '⏱ Awake Time';
              b2.style.cssText = 'padding:7px 12px;border-radius:99px;border:1px solid rgba(168,85,247,0.45);background:rgba(15,23,42,0.88);color:#d8b4fe;font-size:11px;font-weight:600;';
              b2.onclick = function(){ window.BaarishBridge && window.BaarishBridge.openDisplayTimeoutPicker(); };
              box.appendChild(b1); box.appendChild(b2);
              document.body.appendChild(box);
            })();
        """.trimIndent()
        callJs(js)
    }

    private fun showSpeedDialDialog() {
        val arr = SystemTools.getSpeedDials(this)
        val items = (0 until arr.length()).mapNotNull {
            val o = arr.optJSONObject(it) ?: return@mapNotNull null
            "${it + 1}. ${o.optString("label")} — ${o.optString("number")}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Speed Dial Numbers")
            .setItems(if (items.isNotEmpty()) items else arrayOf("No numbers saved yet")) { _, idx ->
                if (idx in 0 until arr.length()) {
                    val o = arr.optJSONObject(idx) ?: return@setItems
                    val lbl = o.optString("label")
                    AlertDialog.Builder(this).setTitle(lbl)
                        .setMessage(o.optString("number"))
                        .setPositiveButton("Call Now") { _, _ -> SystemTools.dialSpeedDial(this, lbl) }
                        .setNegativeButton("Delete") { _, _ ->
                            Toast.makeText(this, SystemTools.deleteSpeedDial(this, lbl), Toast.LENGTH_SHORT).show()
                        }
                        .setNeutralButton("Close", null).show()
                }
            }
            .setPositiveButton("+ Add New") { _, _ -> showAddSpeedDialDialog() }
            .setNegativeButton("Close", null).show()
    }

    private fun showAddSpeedDialDialog() {
        val lay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 8) }
        val etName = EditText(this).apply { hint = "Name (e.g. Mom, Dad, Bestie)" }
        val etNum = EditText(this).apply { hint = "Phone number"; inputType = InputType.TYPE_CLASS_PHONE }
        lay.addView(etName); lay.addView(etNum)
        AlertDialog.Builder(this).setTitle("Add Speed Dial").setView(lay)
            .setPositiveButton("Save") { _, _ ->
                val res = SystemTools.saveSpeedDial(this, etName.text.toString(), etNum.text.toString())
                Toast.makeText(this, res, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showTimeoutDialog() {
        val opts = arrayOf("1 minute", "2 minutes", "5 minutes", "10 minutes")
        val vals = intArrayOf(1, 2, 5, 10)
        val cur = prefs.getInt("screen_timeout_mins", 2)
        val checked = vals.indexOf(cur).coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle("Display Awake Timing")
            .setSingleChoiceItems(opts, checked) { d, which ->
                val res = SystemTools.setDisplayTimeout(this, vals[which])
                Toast.makeText(this, res, Toast.LENGTH_LONG).show()
                d.dismiss()
            }
            .setNegativeButton("Cancel", null).show()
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
        val rem = intent.getStringExtra("spoken_reminder")
        if (!rem.isNullOrBlank()) {
            if (pageLoaded) startReminderConversation(rem) else pendingReminder = rem
        } else if (intent.getBooleanExtra("WAKE_UP", false)) {
            if (pageLoaded) startConversation(true) else pendingWakeUp = true
        }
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
        val uName = prefs.getString("user_name", "")?.trim() ?: ""
        val isAshfaq = uName.lowercase().contains("ashfaq")
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val tod = when { hr < 12 -> "Good morning"; hr < 17 -> "Good afternoon"; else -> "Good evening" }

        if (!isAshfaq) {
            val who = uName.ifBlank { "sir or ma'am" }
            return when {
                lang.startsWith("te") -> "$tod $who, చెప్పండి"
                lang.startsWith("hi") -> "$tod $who, बोलिए कैसे मदद करूँ"
                else -> "$tod $who"
            }
        }
        return when {
            lang.startsWith("te") -> "చెప్పు బంగారం"
            lang.startsWith("hi") -> if (gender == "male") "बोलिए जी" else "बोलिए जान"
            else -> if (gender == "male") "$tod sir" else "$tod, tell me darling"
        }
    }

    private fun startReminderConversation(prompt: String) {
        if (BaarishService.isRunning) startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inConversation = true; wokenByVoice = true; isMuted = false; silenceCount = 0
        callJs("window.onEmotionChange('CARING'); window.onAiStateChange('SPEAKING'); window.onAiReply(${JSONObject.quote(prompt)}, true);")
        voiceEngine.speak(prompt, allowBargeIn = true) { if (inConversation && !isMuted) startListeningForUser() }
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
        val pm = getSystemService(Context.POWER_SERVICE
