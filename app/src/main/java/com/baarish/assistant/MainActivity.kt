package com.baarish.assistant
import android.Manifest
import android.app.NotificationManager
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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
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
private val mh = Handler(Looper.getMainLooper())
private val prefs by lazy { getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }
private var pageLoaded = false
private var pendingWakeUp = false
private var pendingReminder: String? = null
private var inConv = false
private var wokenByVoice = false
private var isMuted = false
private var silCnt = 0
private var lastRms = 0L

private val pickImg = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
if (uri == null) return@registerForActivityResult
Thread {
val b64 = encodeImg(uri)
if (b64 != null) callJs("window.onPhotoSelected(${JSONObject.quote(b64)}, 'image/jpeg')")
else mh.post { Toast.makeText(this, "Could not load image", Toast.LENGTH_SHORT).show() }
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
onBargeIn = { if (inConv && !isMuted) { playChime(); listen() } }
}
webView = findViewById(R.id.webView)
webView.setBackgroundColor(Color.parseColor("#030612"))
webView.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = true }
webView.addJavascriptInterface(BaarishBridge(this), "BaarishBridge")
webView.webViewClient = object : WebViewClient() {
override fun onPageFinished(v: WebView?, u: String?) {
pageLoaded = true; callJs("window.onNativeStateSync && window.onNativeStateSync()"); injectBtns()
val r = pendingReminder
if (!r.isNullOrBlank()) { pendingReminder = null; pendingWakeUp = false; startReminder(r) }
else if (pendingWakeUp) { pendingWakeUp = false; startConv(true) }
}
}
webView.loadUrl("file:///android_asset/index.html")
MainDialogs.requestBasic(this)
onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
override fun handleOnBackPressed() { if (inConv) endConv("Stopped.") else finish() }
})
pendingReminder = intent.getStringExtra("spoken_reminder")
if (intent.getBooleanExtra("WAKE_UP", false)) pendingWakeUp = true
if (getKey().isEmpty() && !pendingWakeUp && pendingReminder == null) startActivity(Intent(this, ConnectActivity::class.java))
}

private fun injectBtns() {
callJs("(function(){if(document.getElementById('bExtraTools'))return;var x=document.createElement('div');x.id='bExtraTools';x.style.cssText='display:flex;gap:8px;position:fixed;bottom:76px;right:10px;z-index:99;';var b1=document.createElement('button');b1.textContent='⚡ Speed Dial';b1.style.cssText='padding:7px 12px;border-radius:99px;border:1px solid #38bdf8;background:#0f172a;color:#7dd3fc;font-size:11px;';b1.onclick=function(){window.BaarishBridge&&window.BaarishBridge.openSpeedDialManager();};var b2=document.createElement('button');b2.textContent='⏱ Awake Time';b2.style.cssText='padding:7px 12px;border-radius:99px;border:1px solid #a855f7;background:#0f172a;color:#d8b4fe;font-size:11px;';b2.onclick=function(){window.BaarishBridge&&window.BaarishBridge.openDisplayTimeoutPicker();};x.appendChild(b1);x.appendChild(b2);document.body.appendChild(x);})();")
}

private fun encodeImg(uri: Uri): String? = runCatching {
val raw = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
val md = max(raw.width, raw.height)
val bmp = if (md > 1024) { val s = 1024f / md; Bitmap.createScaledBitmap(raw, (raw.width * s).toInt().coerceAtLeast(1), (raw.height * s).toInt().coerceAtLeast(1), true) } else raw
val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
if (bmp != raw) bmp.recycle(); raw.recycle()
Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

override fun onResume() { super.onResume(); if (pageLoaded) callJs("window.onNativeStateSync && window.onNativeStateSync()") }
override fun onNewIntent(i: Intent) {
super.onNewIntent(i); setIntent(i)
val r = i.getStringExtra("spoken_reminder")
if (!r.isNullOrBlank()) { if (pageLoaded) startReminder(r) else pendingReminder = r }
else if (i.getBooleanExtra("WAKE_UP", false)) { if (pageLoaded) startConv(true) else pendingWakeUp = true }
}

private fun getKey(): String { val p = prefs.getString("active_provider", "gemini") ?: "gemini"; return prefs.getString("key_$p", null)?.takeIf { it.isNotEmpty() } ?: (prefs.getString("gemini_key", "") ?: "") }
private fun callJs(s: String) { mh.post { if (pageLoaded) webView.evaluateJavascript(s, null) } }
private fun playChime() { runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60).startTone(ToneGenerator.TONE_PROP_ACK, 80) } }

private fun getGreeting(): String {
val lang = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
val g = prefs.getString("voice_gender", "female") ?: "female"
val u = prefs.getString("user_name", "")?.trim() ?: ""
val ash = u.lowercase().contains("ashfaq")
val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
val tod = when { hr < 12 -> "Good morning"; hr < 17 -> "Good afternoon"; else -> "Good evening" }
if (!ash) { val w = u.ifBlank { "sir or ma'am" }; return when { lang.startsWith("te") -> "$tod $w, చెప్పండి"; lang.startsWith("hi") -> "$tod $w, बोलिए"; else -> "$tod $w" } }
return when { lang.startsWith("te") -> "చెప్పు బంగారం"; lang.startsWith("hi") -> if (g == "male") "बोलिए जी" else "बोलिए जान"; else -> if (g == "male") "$tod sir" else "$tod, tell me darling" }
}

private fun startReminder(p: String) {
if (BaarishService.isRunning) startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); inConv = true; wokenByVoice = true; isMuted = false; silCnt = 0
callJs("window.onEmotionChange('CARING');window.onAiStateChange('SPEAKING');window.onAiReply(${JSONObject.quote(p)},true);")
voiceEngine.speak(p, allowBargeIn = true) { if (inConv && !isMuted) listen() }
}

private fun startConv(fromWake: Boolean) {
if (getKey().isEmpty()) { startActivity(Intent(this, ConnectActivity::class.java)); return }
if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { MainDialogs.requestBasic(this); return }
getSystemService(NotificationManager::class.java).cancel(102)
if (BaarishService.isRunning) startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })
window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); inConv = true; wokenByVoice = fromWake; isMuted = false; silCnt = 0
if (fromWake) callJs("document.getElementById('voiceOverlay').classList.remove('hidden');inVoiceOverlay=true;setState('SPEAKING');")
callJs("window.onEmotionChange('CARING');window.onAiStateChange('SPEAKING');")
voiceEngine.speak(getGreeting(), allowBargeIn = false) { if (inConv && !isMuted) listen() }
}

private fun speakCont(t: String, u: String = "") {
val c = t.replace("*", "").replace("#", ""); val e = GeminiHelper.detectEmotion("$u $c")
callJs("window.onEmotionChange(${JSONObject.quote(e)});window.onAiStateChange('SPEAKING');window.onAiReply(${JSONObject.quote(c)},true);")
voiceEngine.speak(c, allowBargeIn = true) { if (inConv && !isMuted) listen() }
}

private fun listen() {
if (!inConv || isMuted) return
callJs("window.onAiStateChange('LISTENING')"); dropStt()
mh.postDelayed({
if (!inConv || isMuted) return@postDelayed
speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
setRecognitionListener(object : RecognitionListener {
override fun onReadyForSpeech(p: Bundle?) {}; override fun onBeginningOfSpeech() {}
override fun onBufferReceived(b: ByteArray?) {}; override fun onPartialResults(p: Bundle?) {}; override fun onEvent(e: Int, p: Bundle?) {}
override fun onRmsChanged(r: Float) { val n = System.currentTimeMillis(); if (n - lastRms > 70) { lastRms = n; callJs("window.onAudioRms(${((r + 2f) / 12f).coerceIn(0.1f, 1.0f)})") } }
override fun onEndOfSpeech() { callJs("window.onAiStateChange('THINKING')") }
override fun onError(e: Int) { if (!inConv || isMuted) return; when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { silCnt++; if (silCnt >= 2) endConv("Going back to sleep.") else { playChime(); listen() } }; SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> listen(); else -> endConv("Mic paused.") } }
override fun onResults(res: Bundle?) {
if (!inConv) return
val u = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
if (u.isEmpty()) { silCnt++; if (silCnt >= 2) endConv("Going back to sleep.") else listen(); return }
silCnt = 0; callJs("window.onEmotionChange(${JSONObject.quote(GeminiHelper.detectEmotion(u))});window.onVoiceRecognized(${JSONObject.quote(u)});")
val l = u.lowercase()
if (l in listOf("bye", "goodbye", "stop", "exit") || l.contains("bye baarish")) { endConv("Okay, call me anytime!"); return }
callJs("window.onAiStateChange('THINKING')"); val k = getKey()
Thread { val r = geminiHelper.sendMessage(k, u); mh.post { if (inConv) speakCont(r, u) } }.start()
}
})
}
val lang = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
speechRecognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang); putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1) })
}, 100)
}

private fun endConv(m: String) { inConv = false; dropStt(); callJs("window.onAiReply(${JSONObject.quote(m)},true);window.onVoiceClosed();"); voiceEngine.speak(m, allowBargeIn = false) { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); if (prefs.getBoolean("service_enabled", false)) ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME }); if (wokenByVoice) { wokenByVoice = false; moveTaskToBack(true) } } }
private fun dropStt() { runCatching { speechRecognizer?.destroy() }; speechRecognizer = null }
override fun onDestroy() { dropStt(); voiceEngine.shutdown(); super.onDestroy() }

fun bridgeSendChat(t: String) { val k = getKey(); if (k.isEmpty()) { mh.post { startActivity(Intent(this, ConnectActivity::class.java)) }; return }; Thread { val r = geminiHelper.sendMessage(k, t); callJs("window.onEmotionChange(${JSONObject.quote(GeminiHelper.detectEmotion("$t $r"))});window.onAiReply(${JSONObject.quote(r)},false);window.onAiStateChange('SPEAKING');"); mh.post { voiceEngine.speak(r, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } } }.start() }
fun bridgeSendImage(t: String, b: String, m: String) { val k = getKey(); if (k.isEmpty()) { mh.post { startActivity(Intent(this, ConnectActivity::class.java)) }; return }; Thread { val r = geminiHelper.sendImageMessage(k, t, b, m); callJs("window.onEmotionChange(${JSONObject.quote(GeminiHelper.detectEmotion("$t $r"))});window.onAiReply(${JSONObject.quote(r)},false);window.onAiStateChange('SPEAKING');"); mh.post { voiceEngine.speak(r, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") } } }.start() }
fun bridgePickImage() = pickImg.launch("image/*")
fun bridgeStartVoice() = startConv(false)
fun bridgeStopVoice() { inConv = false; dropStt(); voiceEngine.stop(); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); if (prefs.getBoolean("service_enabled", false)) ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME }) }
fun bridgeSetMuted(m: Boolean) { isMuted = m; if (m) { dropStt(); voiceEngine.stop(); callJs("window.onAiStateChange('IDLE')") } else if (inConv) listen() }
fun bridgeSpeak(t: String) = voiceEngine.speak(t, allowBargeIn = false) { callJs("window.onAiStateChange('IDLE')") }
fun bridgeClearHistory() = geminiHelper.clearHistory()
fun bridgeApplyVoice() = voiceEngine.applyAndroidSettings(null)
fun bridgeVoicePreview(g: String) { voiceEngine.applyAndroidSettings(null); voiceEngine.speak(if (g == "male") "Ash online." else "Hey, I'm right here.", allowBargeIn = false) }
fun bridgeToggleBg() {
if (BaarishService.isRunning) { prefs.edit().putBoolean("service_enabled", false).apply(); startService(Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_STOP }) }
else { if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { MainDialogs.requestBasic(this); return }; prefs.edit().putBoolean("service_enabled", true).apply(); ContextCompat.startForegroundService(this, Intent(this, BaarishService::class.java).apply { action = BaarishService.ACTION_START }) }
mh.postDelayed({ callJs("window.onNativeStateSync && window.onNativeStateSync()") }, 350)
}
}
