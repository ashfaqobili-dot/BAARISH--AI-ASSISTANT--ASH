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
  private lateinit var offlineTools: PhoneTools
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
  private val clearAwakeTask = Runnable { if (!inConversation) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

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
    offlineTools = PhoneTools(this)
    voiceEngine = VoiceEngine(this).apply {
      onSpeechWord = { callJs("window.onMouthPulse && window.onMouthPulse()") }
      onBargeIn = { if (inConversation && !isMuted) { playChime(); startListeningForUser() } }
    }
    webView = findViewById(R.id.webView)
    setupWebView()
    if (SetupGuide.isCompleted(this)) requestBasicPermissions()
    applyAppAwakeTimer()

    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() { if (inConversation) endConversation("Stopped.") else finish() }
    })

    if (intent.getBooleanExtra("WAKE_UP", false)) pendingWakeUp = true
    if (!pendingWakeUp && !SetupGuide.startIfNeeded(this) && getActiveKey().isEmpty()) {
      startActivity(Intent(this, ConnectActivity::class.java))
    }
    if (!pendingWakeUp) AppUpdater.check(this, manual = false)
  }

  private fun setupWebView() {
    @Suppress("DEPRECATION") window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    webView.setBackgroundColor(Color.parseColor("#030612"))
    webView.isFocusable = true
    webView.isFocusableInTouchMode = true
    webView.requestFocus()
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

  private fun applyAppAwakeTimer() {
    mainHandler.removeCallbacks(clearAwakeTask)
    val mins = prefs.getInt("app_awake_mins", 0)
    if (mins > 0) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      mainHandler.postDelayed(clearAwakeTask, mins * 60000L)
    } else if (!inConversation) {
      window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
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
  override fun onResume() { super.onResume(); SetupGuide.onResumeRefresh(this); webView.requestFocus(); applyAppAwakeTimer(); if (pageLoaded) callJs("window.onNativeStateSync && window.onNativeStateSync()") }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent); setIntent(intent)
    if (intent.getBooleanExtra("WAKE_UP", false)) { if (pageLoaded) startConversation(true) else pendingWakeUp = true }
  }

  private fun getActiveKey(): String {
    val prov = prefs.getString("active_provider", "gemini") ?: "gemini"
    return prefs.getString("key_$prov", null)?.takeIf { it.isNotEmpty() } ?: (prefs.getString("gemini_key", "") ?: "")
  }

  private fun hasAnyKey(): Boolean = getActiveKey().isNotEmpty() || listOf("key_groq", "key_nvidia", "key_gemini", "key_openrouter", "key_claude").any { !prefs.getString(it, null).isNullOrEmpty() }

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
      return when { lang.startsWith("te") -> "$tod $who, చెప్పండి"; lang.startsWith("hi") -> "$tod $who, बोलिए कैसे मदद करूँ"; else -> "$tod $who" }
    }
    return when {
      lang.startsWith("te") -> "చెప్పు బంగారం"
      lang.startsWith("hi") -> if (gender == "male") "बोलिए जी" else "बोलिए जान"
      else -> if (gender == "male") "$tod sir" else "$tod, tell me darling"
    }
  }

  private fun startConversation(fromWakeWord: Boolean) {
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
            val key = getActiveKey(); val onlineCapable = hasAnyKey()
            Thread {
              val r = if (onlineCapable) geminiHelper.sendMessage(key, u)
              else offlineTools.tryDirectFallback(u) ?: "I'm in offline mode. Add an AI key in settings for full chat, or ask me to call, open apps, play music, or set alarms."
              mainHandler.post { if (inConversation) speakAndContinue(r, u) }
            }.start()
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
    applyAppAwakeTimer()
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
      .setPositiveButton("Open Accessibility") { _, _ -> safeStartSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
      .setNegativeButton("Cancel", null).show()
  }
  private fun safeStartSettings(intent: Intent, fallbackAction: String? = null) {
    try { startActivity(intent) } catch (_: Exception) {
      if (fallbackAction != null) {
        try { startActivity(Intent(fallbackAction)) } catch (_: Exception) { openAppInfo() }
      } else openAppInfo()
    }
  }

  private fun openAppInfo() {
    try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$packageName") }) }
    catch (_: Exception) { Toast.makeText(this, "Open Settings -> Apps -> Baarish manually.", Toast.LENGTH_LONG).show() }
  }

  private fun runPermissionWizard() {
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    val nm = getSystemService(NotificationManager::class.java)
    val batOk = pm.isIgnoringBatteryOptimizations(packageName)
    val ovlOk = Settings.canDrawOverlays(this)
    val wrtOk = Settings.System.canWrite(this)
    val dndOk = nm.isNotificationPolicyAccessGranted
    val fsiOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || nm.canUseFullScreenIntent()

    val items = arrayOf(
      "${if (batOk) "✅" else "❌"} Battery Unrestricted (Background Wake)",
      "${if (ovlOk) "✅" else "❌"} Display Over Other Apps (Floating Baarish)",
      "${if (wrtOk) "✅" else "❌"} Modify System Settings (Brightness / Timeout)",
      "${if (dndOk) "✅" else "❌"} Do Not Disturb Access (Silent / DND)",
      "${if (fsiOk) "✅" else "❌"} Lock-Screen Full-Screen Wake",
      "📱 Runtime Permissions (Mic, Contacts, Phone, Call Screen, SMS)",
      "⚙️ Open App Info (Restricted Settings / Pop-ups / Autostart)"
    )

    AlertDialog.Builder(this)
      .setTitle("Lock-Screen, Battery & Permissions")
      .setItems(items) { _, which ->
        when (which) {
          0 -> safeStartSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")), Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
          1 -> safeStartSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
          2 -> safeStartSettings(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")), Settings.ACTION_MANAGE_WRITE_SETTINGS)
          3 -> safeStartSettings(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
          4 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) safeStartSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))) else openAppInfo()
          5 -> requestBasicPermissions()
          6 -> openAppInfo()
        }
      }
      .setPositiveButton("Fix Next Missing") { _, _ ->
        requestBasicPermissions()
        when {
          !batOk -> safeStartSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")), Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
          !ovlOk -> safeStartSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
          !wrtOk -> safeStartSettings(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")), Settings.ACTION_MANAGE_WRITE_SETTINGS)
          !dndOk -> safeStartSettings(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
          !fsiOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> safeStartSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
          else -> openAppInfo()
        }
      }
      .setNeutralButton("Guided Setup") { _, _ -> SetupGuide.resetAndLaunch(this) }
      .setNegativeButton("Close", null)
      .show()
  }

  private fun requestBasicPermissions() {
    val needed = mutableListOf(
      Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
      Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR,
      Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
      Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.SEND_SMS
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) needed.add(Manifest.permission.BLUETOOTH_CONNECT)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) needed.add(Manifest.permission.POST_NOTIFICATIONS)
    val missing = needed.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
    if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
  }

  private fun destroyRecognizer() { try { speechRecognizer?.destroy() } catch (_: Exception) {} finally { speechRecognizer = null } }
  override fun onDestroy() { mainHandler.removeCallbacks(clearAwakeTask); SetupGuide.dismiss(); destroyRecognizer(); voiceEngine.shutdown(); super.onDestroy() }
  inner class BaarishBridge {
    @JavascriptInterface fun focusKeyboard() = mainHandler.post {
      webView.isFocusable = true
      webView.isFocusableInTouchMode = true
      webView.requestFocus()
      val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
      imm.showSoftInput(webView, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    @JavascriptInterface fun sendChat(text: String) {
      val key = getActiveKey(); val onlineCapable = hasAnyKey()
      if (!onlineCapable) {
        val off = offlineTools.tryDirectFallback(text)
        if (off == null) {
          callJs("window.onAiReply(\"Add an AI key in Settings for full chat!\", false); window.onAiStateChange('IDLE');")
          mainHandler.post { startActivity(Intent(this@MainActivity, ConnectActivity::class.java)) }
          return
        }
        val emo = GeminiHelper.detectEmotion("$text $off")
        callJs("window.onEmotionChange(${JSONObject.quote(emo)}); window.onAiReply(${JSONObject.quote(off)}, false); window.onAiStateChange('SPEAKING');")
        mainHandler.post { voiceEngine.speak(off, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } }
        return
      }
      Thread {
        try {
          val r = geminiHelper.sendMessage(key, text)
          val emo = GeminiHelper.detectEmotion("$text $r")
          callJs("window.onEmotionChange(${JSONObject.quote(emo)}); window.onAiReply(${JSONObject.quote(r)}, false); window.onAiStateChange('SPEAKING');")
          mainHandler.post { voiceEngine.speak(r, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } }
        } catch (t: Throwable) {
          val err = "Error: ${t.localizedMessage ?: "Something went wrong"}"
          callJs("window.onAiReply(${JSONObject.quote(err)}, false); window.onAiStateChange('IDLE');")
        }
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
      inConversation = false; destroyRecognizer(); voiceEngine.stop(); applyAppAwakeTimer()
      if (prefs.getBoolean("service_enabled", false)) ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME })
    }
    @JavascriptInterface fun speakText(text: String) = mainHandler.post {
      voiceEngine.speak(text.replace("*", "").replace("#", ""), allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") }
    }
    @JavascriptInterface fun copyText(text: String) = mainHandler.post {
      val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cm.setPrimaryClip(ClipData.newPlainText("Baarish", text))
    }
    @JavascriptInterface fun clearNativeHistory() { geminiHelper.clearHistory() }
    @JavascriptInterface fun setVoiceMuted(muted: Boolean) = mainHandler.post {
      isMuted = muted
      if (muted) { destroyRecognizer(); voiceEngine.stop() }
      else if (inConversation) startListeningForUser()
    }
    @JavascriptInterface fun toggleWakeService() = mainHandler.post { toggleBackgroundService() }
    @JavascriptInterface fun setVoiceGender(gender: String) {
      prefs.edit().putString("voice_gender", if (gender == "male") "male" else "female").apply()
    }
    @JavascriptInterface fun saveVoiceSettings(lang: String, speed: Float) {
      prefs.edit().putString("speech_lang", lang).putFloat("speech_speed", speed).apply()
    }
    @JavascriptInterface fun setUserName(name: String) {
      prefs.edit().putString("user_name", name.trim()).apply()
    }
    @JavascriptInterface fun setAppAwakeMinutes(mins: Int) = mainHandler.post {
      prefs.edit().putInt("app_awake_mins", mins).apply()
      applyAppAwakeTimer()
    }
    @JavascriptInterface fun setPhoneTimeoutMinutes(mins: Int) = mainHandler.post {
      val msg = SystemTools.setPhoneScreenTimeout(this@MainActivity, mins)
      Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
    }
    @JavascriptInterface fun getSpeedDials(): String = prefs.getString("speed_dials", "[]") ?: "[]"
    @JavascriptInterface fun addSpeedDial(name: String, number: String) {
      val arr = try { org.json.JSONArray(getSpeedDials()) } catch (_: Exception) { org.json.JSONArray() }
      val out = org.json.JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        if (!o.optString("name").equals(name.trim(), true)) out.put(o)
      }
      out.put(JSONObject().put("name", name.trim()).put("number", number.trim()))
      prefs.edit().putString("speed_dials", out.toString()).apply()
    }
    @JavascriptInterface fun deleteSpeedDial(name: String) {
      val arr = try { org.json.JSONArray(getSpeedDials()) } catch (_: Exception) { org.json.JSONArray() }
      val out = org.json.JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        if (!o.optString("name").equals(name.trim(), true)) out.put(o)
      }
      prefs.edit().putString("speed_dials", out.toString()).apply()
    }
    @JavascriptInterface fun runGuidedSetup() = mainHandler.post { SetupGuide.resetAndLaunch(this@MainActivity) }
    @JavascriptInterface fun checkUpdates() = mainHandler.post { AppUpdater.check(this@MainActivity, manual = true) }
    @JavascriptInterface fun openVoiceIdSetup() = mainHandler.post {
      VoiceAuth.showEnrollDialog(this@MainActivity) { callJs("window.onNativeStateSync && window.onNativeStateSync()") }
    }
    @JavascriptInterface fun getNativeState(): String {
      val prov = prefs.getString("active_provider", "gemini") ?: "gemini"
      val mod = prefs.getString("active_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
      val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
      val accOn = BaarishAccessibilityService.instance != null
      val ovlOn = Settings.canDrawOverlays(this@MainActivity)
      val batOn = pm.isIgnoringBatteryOptimizations(packageName)
      val memCnt = try {
        offlineTools.brain.readableDatabase.rawQuery("SELECT COUNT(*) FROM memories", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
      } catch (_: Exception) { 0 }
      return JSONObject()
        .put("wakeOn", BaarishService.isRunning)
        .put("lang", prefs.getString("speech_lang", "en-IN") ?: "en-IN")
        .put("speed", prefs.getFloat("speech_speed", 1.12f).toDouble())
        .put("appAwakeMins", prefs.getInt("app_awake_mins", 0))
        .put("phoneTimeoutMins", 2)
        .put("userName", prefs.getString("user_name", "") ?: "")
        .put("gender", prefs.getString("voice_gender", "female") ?: "female")
        .put("provider", prov.uppercase())
        .put("model", mod)
        .put("wakeDebug", BaarishService.lastHeardDebug)
        .put("accOn", accOn)
        .put("ovlOn", ovlOn)
        .put("batOn", batOn)
        .put("voiceIdOn", VoiceAuth.isEnabled(this@MainActivity))
        .put("memCount", memCnt)
        .toString()
    }
    @JavascriptInterface fun openAccessibility() = mainHandler.post { openAccessibilitySetup() }
    @JavascriptInterface fun openAccessibilitySetup() = mainHandler.post { this@MainActivity.openAccessibilitySetup() }
    @JavascriptInterface fun openPermissions() = mainHandler.post { runPermissionWizard() }
    @JavascriptInterface fun runPermissions() = mainHandler.post { runPermissionWizard() }
    @JavascriptInterface fun runPermissionWizard() = mainHandler.post { this@MainActivity.runPermissionWizard() }
    @JavascriptInterface fun openConnect() = mainHandler.post { startActivity(Intent(this@MainActivity, ConnectActivity::class.java)) }
    @JavascriptInterface fun openSettings() = mainHandler.post { startActivity(Intent(this@MainActivity, ConnectActivity::class.java)) }
  }
}
  
