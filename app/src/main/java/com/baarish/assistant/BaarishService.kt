package com.baarish.assistant
import android.Manifest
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
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener as ASListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlin.math.abs

class BaarishService : Service() {
companion object {
const val ACTION_START = "com.baarish.assistant.START"
const val ACTION_PAUSE = "com.baarish.assistant.PAUSE"
const val ACTION_RESUME = "com.baarish.assistant.RESUME"
const val ACTION_STOP = "com.baarish.assistant.STOP"
const val ACTION_REMINDER_TRIGGER = "ACTION_REMINDER_TRIGGER"
@Volatile var isRunning = false
@Volatile var lastHeardDebug = "Waiting..."
}
private val mh = Handler(Looper.getMainLooper())
private val prefs get() = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
private var model: Model? = null
private var vosk: SpeechService? = null
private lateinit var gemini: GeminiHelper
private lateinit var voice: VoiceEngine
private var stt: SpeechRecognizer? = null
private var wm: WindowManager? = null
private var ev: EdgeGlowView? = null
private var ep: WindowManager.LayoutParams? = null
private var girl: AnimePopupView? = null
@Volatile private var waking = false
private var inOv = false
private var sil = 0
private var lastN = 0L

private val vl = object : VListener {
override fun onPartialResult(h: String?) = checkWake(h, "partial", false)
override fun onResult(h: String?) = checkWake(h, "text", true)
override fun onFinalResult(h: String?) = checkWake(h, "text", true)
override fun onError(e: Exception?) { stopVosk(); setNotif("Mic retrying..."); if (isRunning && !waking && !inOv) mh.postDelayed({ startVosk() }, 900) }
override fun onTimeout() {}
}

override fun onCreate() {
super.onCreate()
val nm = getSystemService(NotificationManager::class.java)
nm.createNotificationChannel(NotificationChannel("bg_ch", "Baarish", NotificationManager.IMPORTANCE_LOW))
nm.createNotificationChannel(NotificationChannel("wk_ch", "Wake", NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
gemini = GeminiHelper(this)
voice = VoiceEngine(this).apply { onSpeechWord = { girl?.pulseMouth() }; onBargeIn = { if (inOv) { chime(); listenBg() } } }
wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
}

override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
when (intent?.action) {
ACTION_STOP -> { isRunning = false; endOv(); stopVosk(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
ACTION_PAUSE -> { endOv(); stopVosk(); return START_STICKY }
ACTION_RESUME -> { waking = false; if (!inOv) startVosk(); return START_STICKY }
ACTION_REMINDER_TRIGGER -> {
fg("Reminder active...")
val p = intent.getStringExtra("spoken_reminder") ?: "You have a reminder!"
waking = true; stopVosk()
if (Settings.canDrawOverlays(this)) mh.post { inOv = true; sil = 0; showOv(); setEmo("CARING"); speakBg(p, false) } else launchFull(p)
return START_STICKY
}
else -> { fg("Starting Rain/Ash/Baby/Bro/Hi..."); isRunning = true; waking = false; initVosk(); return START_STICKY }
}
}

private fun fg(t: String) {
val n = mkNotif(t)
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(101, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(101, n)
}

private fun initVosk() {
if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { setNotif("Mic missing!"); return }
if (model != null) { startVosk(); return }
setNotif("Loading model...")
Thread {
try {
val d = File(filesDir, "vosk-model"); val f = File(d, "model_ready.flag")
if (!f.exists()) { d.deleteRecursively(); copyA("model", d); f.createNewFile() }
model = Model(d.absolutePath); startVosk()
} catch (e: Exception) { setNotif("Model err: ${e.message}") }
}.start()
}

private fun copyA(p: String, dst: File) {
val l = assets.list(p) ?: return
if (l.isEmpty()) { dst.parentFile?.mkdirs(); assets.open(p).use { i -> FileOutputStream(dst).use { o -> i.copyTo(o) } } }
else { dst.mkdirs(); for (c in l) copyA("$p/$c", File(dst, c)) }
}

@Synchronized private fun startVosk() {
val m = model ?: return; if (vosk != null || inOv) return
if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
try { vosk = SpeechService(Recognizer(m, 16000f), 16000f).apply { startListening(vl) }; setNotif("Active: Rain/Ash/Baby/Bro/Hi") }
catch (e: Exception) { setNotif("Mic busy: ${e.message}") }
}

@Synchronized private fun stopVosk() { runCatching { vosk?.stop(); vosk?.shutdown() }; vosk = null }

private fun checkWake(js: String?, k: String, fin: Boolean) {
if (js.isNullOrEmpty() || waking || inOv) return
val txt = try { JSONObject(js).optString(k, "").trim().lowercase() } catch (_: Exception) { "" }
if (txt.isEmpty()) return; lastHeardDebug = txt
val now = System.currentTimeMillis()
if (fin || now - lastN > 1500) { lastN = now; setNotif("Heard: \"$txt\"") }
val ph = listOf("hey rain", "hey reign", "hi rain", "hey ash", "hi ash", "ok ash", "hey baby", "ok baby", "hi baby", "hey bro", "ok bro", "hi bro", "hi baarish", "hey baarish", "baarish", "barish")
val ew = setOf("rain", "reign", "rane", "ash", "baby", "babies", "bro", "grow", "pro", "hi")
if (ph.any { txt.contains(it) } || txt.split(Regex("\\s+")).any { it in ew }) {
waking = true; stopVosk()
val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
if (!km.isKeyguardLocked && Settings.canDrawOverlays(this)) mh.post { startOv() } else launchFull(null)
}
}

private fun launchFull(rem: String?) {
runCatching { @Suppress("DEPRECATION") (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "Baarish::WL").acquire(5000L) }
val wi = Intent(this, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT); putExtra("WAKE_UP", true); if (!rem.isNullOrBlank()) putExtra("spoken_reminder", rem) }
val pi = PendingIntent.getActivity(this, 0, wi, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
val n = NotificationCompat.Builder(this, "wk_ch").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(if (rem != null) "Baarish Reminder" else "Baarish").setContentText(rem ?: "Tap to open").setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL).setFullScreenIntent(pi, true).setAutoCancel(true).build()
getSystemService(NotificationManager::class.java).notify(102, n)
try { (BaarishAccessibilityService.instance ?: this).startActivity(wi) } catch (_: Exception) { waking = false; startVosk() }
}

private fun getKey(): String { val prov = prefs.getString("active_provider", "gemini") ?: "gemini"; return prefs.getString("key_$prov", null)?.takeIf { it.isNotEmpty() } ?: (prefs.getString("gemini_key", "") ?: "") }
private fun greet(): String {
val lang = prefs.getString("speech_lang", "en-IN") ?: "en-IN"; val g = prefs.getString("voice_gender", "female") ?: "female"; val u = prefs.getString("user_name", "")?.trim() ?: ""; val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); val tod = when { hr < 12 -> "Good morning"; hr < 17 -> "Good afternoon"; else -> "Good evening" }
if (!u.lowercase().contains("ashfaq")) { val w = u.ifBlank { "sir or ma'am" }; return when { lang.startsWith("te") -> "$tod $w, చెప్పండి"; lang.startsWith("hi") -> "$tod $w, बोलिए"; else -> "$tod $w" } }
return when { lang.startsWith("te") -> "చెప్పు బంగారం"; lang.startsWith("hi") -> if (g == "male") "बोलिए जी" else "बोलिए जान"; else -> if (g == "male") "$tod sir" else "$tod, tell me darling" }
}
private fun chime() { runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60).startTone(ToneGenerator.TONE_PROP_ACK, 80) } }
private fun startOv() { inOv = true; sil = 0; showOv(); setEmo("CARING"); if (getKey().isEmpty()) { speakBg("Connect your AI key first.", true); return }; speakBg(greet(), false) }
private fun speakBg(t: String, stop: Boolean) { setSt("SPEAKING"); voice.speak(t.replace("*", "").replace("#", ""), allowBargeIn = !stop) { if (stop || !inOv) finishOv() else listenBg() } }

private fun listenBg() {
if (!inOv) return; setSt("LISTENING"); dropStt()
mh.postDelayed({
if (!inOv) return@postDelayed
stt = SpeechRecognizer.createSpeechRecognizer(this).apply {
setRecognitionListener(object : ASListener {
override fun onReadyForSpeech(p: Bundle?) {}; override fun onBeginningOfSpeech() {}
override fun onBufferReceived(b: ByteArray?) {}; override fun onPartialResults(p: Bundle?) {}; override fun onEvent(e: Int, p: Bundle?) {}; override fun onRmsChanged(r: Float) {}
override fun onEndOfSpeech() { setSt("THINKING") }
override fun onError(e: Int) { if (!inOv) return; when (e) { SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { sil++; if (sil >= 2) { inOv = false; speakBg("Going back to sleep.", true) } else { chime(); listenBg() } }; SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> listenBg(); else -> { endOv(); launchFull(null) } } }
override fun onResults(res: Bundle?) {
if (!inOv) return; val u = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
if (u.isEmpty()) { sil++; if (sil >= 2) { inOv = false; speakBg("Going back to sleep.", true) } else listenBg(); return }
sil = 0; setSt("THINKING"); setEmo(GeminiHelper.detectEmotion(u)); val l = u.lowercase()
if (l in listOf("bye", "goodbye", "stop", "exit") || l.contains("bye baarish")) { inOv = false; speakBg("Call me anytime!", true); return }
val k = getKey()
Thread { val r = gemini.sendMessage(k, u); mh.post { if (inOv) { setEmo(GeminiHelper.detectEmotion("$u $r")); if (r.startsWith("AI error")) Toast.makeText(this@BaarishService, r, Toast.LENGTH_SHORT).show(); speakBg(r, false) } } }.start()
}
})
}
val lang = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
stt?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang); putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1) })
}, 100)
}

private fun finishOv() { endOv(); waking = false; if (isRunning) startVosk() }
private fun endOv() { inOv = false; voice.stop(); dropStt(); mh.post { girl?.let { runCatching { wm?.removeView(it) } }; girl = null; ev?.let { runCatching { wm?.removeView(it) } }; ev = null; ep = null } }

private fun showOv() {
if (girl != null || !Settings.canDrawOverlays(this)) return; val d = resources.displayMetrics.density
if (ev == null) {
val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
val v = EdgeGlowView(this); ev = v; ep = lp; runCatching { wm?.addView(v, lp) }
}
val sz = (128 * d).toInt()
val p = WindowManager.LayoutParams(sz, sz, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (24 * d).toInt() }
val g = AnimePopupView(this); var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var dr = false
g.setOnTouchListener { _, e -> when (e.action) {
MotionEvent.ACTION_DOWN -> { ix = p.x; iy = p.y; tx = e.rawX; ty = e.rawY; dr = false; true }
MotionEvent.ACTION_MOVE -> { val dx = (e.rawX - tx).toInt(); val dy = (ty - e.rawY).toInt(); if (abs(dx) > 10 || abs(dy) > 10) dr = true; if (dr) { p.x = ix + dx; p.y = iy + dy; runCatching { wm?.updateViewLayout(g, p) } }; true }
MotionEvent.ACTION_UP -> { if (!dr) { if (girl?.state == "SPEAKING") { voice.stop(); chime(); listenBg() } else finishOv() }; true }
else -> false
} }
girl = g; runCatching { wm?.addView(g, p); setSt("LISTENING") }
}

private fun setSt(st: String) { mh.post { girl?.state = st; ev?.state = st; val v = ev; val p = ep; if (v != null && p != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { if (st == "THINKING") { p.flags = p.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND; p.blurBehindRadius = 32 } else { p.flags = p.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv(); p.blurBehindRadius = 0 }; wm?.updateViewLayout(v, p) } } }
private fun setEmo(em: String) { mh.post { girl?.emotion = em; ev?.emotion = em } }
private fun dropStt() { runCatching { stt?.destroy() }; stt = null }
private fun setNotif(t: String) { if (isRunning) runCatching { getSystemService(NotificationManager::class.java).notify(101, mkNotif(t)) } }
private fun mkNotif(t: String): Notification = NotificationCompat.Builder(this, "bg_ch").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Baarish AI").setContentText(t).setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).build()
override fun onDestroy() { isRunning = false; endOv(); voice.shutdown(); stopVosk(); model?.close(); model = null; super.onDestroy() }
override fun onBind(intent: Intent?): IBinder? = null
}

class BootReceiver : BroadcastReceiver() {
override fun onReceive(context: Context, intent: Intent) {
if (intent.action == Intent.ACTION_BOOT_COMPLETED && context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getBoolean("service_enabled", false)) {
ContextCompat.startForegroundService(context, Intent(context, BaarishService::class.java).apply { action = BaarishService.ACTION_START })
}
}
}

