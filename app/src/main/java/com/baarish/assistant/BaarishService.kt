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
import android.text.TextUtils
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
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

class BaarishService : Service() {

    companion object {
        const val ACTION_START = "com.baarish.assistant.START"
        const val ACTION_PAUSE = "com.baarish.assistant.PAUSE"
        const val ACTION_RESUME = "com.baarish.assistant.RESUME"
        const val ACTION_STOP = "com.baarish.assistant.STOP"
        @Volatile var isRunning = false
        @Volatile var lastHeardDebug = "Waiting..."
    }

    private val mh = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var voskSvc: SpeechService? = null
    private lateinit var gemini: GeminiHelper
    private lateinit var voice: VoiceEngine
    private var stt: SpeechRecognizer? = null
    private var wm: WindowManager? = null
    private var popRoot: LinearLayout? = null
    private var popOrb: TextView? = null
    private var popSt: TextView? = null
    private var popTxt: TextView? = null
    private var orbAnim: ObjectAnimator? = null
    @Volatile private var waking = false
    private var inOverlay = false
    private var silCnt = 0
    private var lastNotif = 0L

    private val vListener = object : VoskListener {
        override fun onPartialResult(h: String?) = checkWake(h, "partial", false)
        override fun onResult(h: String?) = checkWake(h, "text", true)
        override fun onFinalResult(h: String?) = checkWake(h, "text", true)
        override fun onError(e: Exception?) {
            stopVosk(); setNotif("Mic retrying...")
            if (isRunning && !waking && !inOverlay) mh.postDelayed({ startVosk() }, 1200)
        }
        override fun onTimeout() {}
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("bg_ch", "Baarish Listener", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("wk_ch", "Baarish Wake", NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        gemini = GeminiHelper(this); voice = VoiceEngine(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { isRunning = false; endOverlay(); stopVosk(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
            ACTION_PAUSE -> { endOverlay(); stopVosk(); return START_STICKY }
            ACTION_RESUME -> { waking = false; if (!inOverlay) startVosk(); return START_STICKY }
            else -> {
                val n = mkNotif("Starting 'Rain / Hey Rain / Hey Baarish'...")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(101, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(101, n)
                isRunning = true; waking = false; initVosk(); return START_STICKY
            }
        }
    }

    private fun initVosk() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { setNotif("❌ Mic permission missing!"); return }
        if (model != null) { startVosk(); return }
        setNotif("Loading voice model...")
        Thread {
            try {
                val d = File(filesDir, "vosk-model"); val f = File(d, "model_ready.flag")
                if (!f.exists()) { d.deleteRecursively(); copyAssets("model", d); f.createNewFile() }
                model = Model(d.absolutePath); startVosk()
            } catch (e: Exception) { setNotif("❌ Model error: ${e.message}") }
        }.start()
    }

    private fun copyAssets(path: String, dst: File) {
        val list = assets.list(path) ?: return
        if (list.isEmpty()) { dst.parentFile?.mkdirs(); assets.open(path).use { i -> FileOutputStream(dst).use { o -> i.copyTo(o) } } }
        else { dst.mkdirs(); for (c in list) copyAssets("$path/$c", File(dst, c)) }
    }

    @Synchronized private fun startVosk() {
        val m = model ?: return
        if (voskSvc != null || inOverlay) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        try { voskSvc = SpeechService(Recognizer(m, 16000.0f), 16000.0f).apply { startListening(vListener) }; setNotif("✅ Active: Say 'Rain' or 'Hey Baarish'") }
        catch (e: Exception) { setNotif("❌ Mic busy: ${e.message}") }
    }

    @Synchronized private fun stopVosk() {
        try { voskSvc?.stop(); voskSvc?.shutdown() } catch (_: Exception) {} finally { voskSvc = null }
    }

    private fun checkWake(jsonStr: String?, key: String, isFinal: Boolean) {
        if (jsonStr.isNullOrEmpty() || waking || inOverlay) return
        val txt = try { JSONObject(jsonStr).optString(key, "").trim().lowercase() } catch (_: Exception) { "" }
        if (txt.isEmpty()) return
        lastHeardDebug = txt
        val now = System.currentTimeMillis()
        if (isFinal || now - lastNotif > 1600) { lastNotif = now; setNotif("✅ Active (Heard: \"$txt\")") }
        val wakes = listOf("hey rain", "hey reign", "hi rain", "a rain", "hey ray", "hey brain", "hey train", "hey lane",
            "hey baarish", "hey barish", "baarish", "barish", "bareesh", "bi racial", "biracial", "riches", "bearish",
            "hey irish", "irish", "by rich", "buy rich", "my rich", "hey rich", "hi rich", "hey parish", "parish",
            "hey perish", "perish", "hey varish", "relish", "radish", "hey bash", "a barish", "hi barish", "hey boris",
            "hey barry", "hey harish", "hey paresh", "hey polish", "hey british", "hey body", "hey buddies")
        if (wakes.any { txt.contains(it) } || txt.split(Regex("\\s+")).any { it in listOf("rain", "reign", "rane") }) triggerWake()
    }

    private fun triggerWake() {
        waking = true; stopVosk()
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked && Settings.canDrawOverlays(this)) { mh.post { startOverlay() }; return }
        launchFull()
    }

    private fun launchFull() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            pm.newWakeLock(PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE, "Baarish::WL").acquire(5000L)
        } catch (_: Exception) {}
        val wi = Intent(this, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT); putExtra("WAKE_UP", true) }
        val pi = PendingIntent.getActivity(this, 0, wi, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "wk_ch").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Baarish is listening").setContentText("Tap to open").setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_CALL).setFullScreenIntent(pi, true).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(102, n)
        try { (BaarishAccessibilityService.instance ?: this).startActivity(wi) } catch (_: Exception) { waking = false; startVosk() }
    }

    private fun getKey(): String {
        val p = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
        val prov = p.getString("active_provider", "gemini") ?: "gemini"
        return p.getString("key_$prov", null)?.takeIf { it.isNotEmpty() } ?: (p.getString("gemini_key", "") ?: "")
    }

    private fun startOverlay() {
        inOverlay = true; silCnt = 0; showPopup()
        if (getKey().isEmpty()) { speakBg("Please open Baarish and connect your AI model.", true); return }
        mh.postDelayed({ if (inOverlay) speakBg("Yes?", false) }, 120)
    }

    private fun speakBg(text: String, stopAfter: Boolean) {
        val clean = text.replace("*", "").replace("#", "")
        updPopup("SPEAKING", clean)
        voice.speak(clean) { if (stopAfter || !inOverlay) finishOverlay() else listenBg() }
    }

    private fun listenBg() {
        if (!inOverlay) return
        updPopup("LISTENING", null); dropStt()
        mh.postDelayed({
            if (!inOverlay) return@postDelayed
            stt = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : AndroidSpeechListener {
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(r: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() { updPopup("THINKING", null) }
                    override fun onError(err: Int) {
                        if (!inOverlay) return
                        when (err) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                silCnt++; if (silCnt >= 2) { inOverlay = false; speakBg("Going back to sleep.", true) } else speakBg("Say that again?", false)
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> listenBg()
                            else -> { endOverlay(); launchFull() }
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        if (!inOverlay) return
                        val u = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
                        if (u.isEmpty()) { silCnt++; if (silCnt >= 2) { inOverlay = false; speakBg("Going back to sleep.", true) } else listenBg(); return }
                        silCnt = 0; updPopup("THINKING", "You: $u")
                        val l = u.lowercase()
                        if (l in listOf("bye", "goodbye", "stop", "exit") || l.contains("bye baarish") || l.contains("that's all")) { inOverlay = false; speakBg("Okay, call me anytime!", true); return }
                        val key = getKey()
                        Thread { val r = gemini.sendMessage(key, u); mh.post { if (inOverlay) speakBg(r, false) } }.start()
                    }
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(e: Int, p: Bundle?) {}
                })
            }
            val lang = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("speech_lang", "en-IN") ?: "en-IN"
            val ri = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang); putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
            }
            stt?.startListening(ri)
        }, 250)
    }

    private fun finishOverlay() { endOverlay(); waking = false; if (isRunning) startVosk() }
    private fun endOverlay() { inOverlay = false; voice.stop(); dropStt(); hidePopup() }

    private fun showPopup() {
        if (popRoot != null || !Settings.canDrawOverlays(this)) return
        val d = resources.displayMetrics.density
        val p = WindowManager.LayoutParams((resources.displayMetrics.widthPixels * 0.92).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (28 * d).toInt() }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (16 * d).toInt()); elevation = 24f
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#F5070B18"), Color.parseColor("#F5111834"))).apply { cornerRadius = 26f * d; setStroke(3, Color.parseColor("#886366F1")) }
        }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val orb = TextView(this).apply { layoutParams = LinearLayout.LayoutParams((42 * d).toInt(), (42 * d).toInt()); gravity = Gravity.CENTER; text = "✦"; textSize = 18f; setTextColor(Color.WHITE) }
        val stv = TextView(this).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = (12 * d).toInt() }; text = "BAARISH AI • Listening..."; textSize = 14f; setTextColor(Color.parseColor("#38BDF8")) }
        val x = TextView(this).apply { text = "✕"; textSize = 18f; setTextColor(Color.parseColor("#94A3B8")); setPadding((12 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt()); setOnClickListener { finishOverlay() } }
        hdr.addView(orb); hdr.addView(stv); hdr.addView(x)
        val btv = TextView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * d).toInt() }; text = "Speak naturally..."; textSize = 15f; setTextColor(Color.parseColor("#F1F5F9")); maxLines = 5; ellipsize = TextUtils.TruncateAt.END }
        card.addView(hdr); card.addView(btv); popRoot = card; popOrb = orb; popSt = stv; popTxt = btv
        try { wm?.addView(card, p); updPopup("LISTENING", null) } catch (_: Exception) { popRoot = null }
    }

    private fun updPopup(st: String, msg: String?) {
        val orb = popOrb ?: return
        mh.post {
            orbAnim?.cancel()
            val (cols, ico, lbl) = when (st) {
                "LISTENING" -> Triple(intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#3B82F6")), "◉", "BAARISH AI • Listening...")
                "THINKING" -> Triple(intArrayOf(Color.parseColor("#A855F7"), Color.parseColor("#6366F1")), "✦", "BAARISH AI • Thinking...")
                else -> Triple(intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#06B6D4")), "◈", "BAARISH AI • Speaking...")
            }
            orb.text = ico; orb.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, cols).apply { shape = GradientDrawable.OVAL; setStroke(3, Color.parseColor("#99FFFFFF")) }
            popSt?.text = lbl; popSt?.setTextColor(Color.parseColor(when (st) { "LISTENING" -> "#38BDF8"; "THINKING" -> "#C084FC"; else -> "#34D399" }))
            if (!msg.isNullOrEmpty()) popTxt?.text = msg
            orbAnim = ObjectAnimator.ofPropertyValuesHolder(orb, PropertyValuesHolder.ofFloat("scaleX", 1f, 1.15f), PropertyValuesHolder.ofFloat("scaleY", 1f, 1.15f)).apply { duration = 500L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start() }
        }
    }

    private fun hidePopup() { mh.post { orbAnim?.cancel(); orbAnim = null; popRoot?.let { try { wm?.removeView(it) } catch (_: Exception) {} }; popRoot = null; popOrb = null; popSt = null; popTxt = null } }
    private fun dropStt() { try { stt?.destroy() } catch (_: Exception) {} finally { stt = null } }
    private fun setNotif(t: String) { if (isRunning) try { getSystemService(NotificationManager::class.java).notify(101, mkNotif(t)) } catch (_: Exception) {} }

    private fun mkNotif(t: String): Notification {
        val pi = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "bg_ch").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Baarish AI").setContentText(t).setContentIntent(pi).setOngoing(true).build()
    }

    override fun onDestroy() { isRunning = false; endOverlay(); voice.shutdown(); stopVosk(); model?.close(); model = null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getBoolean("service_enabled", false)) {
            ContextCompat.startForegroundService(context, Intent(context, BaarishService::class.java).apply { action = BaarishService.ACTION_START })
        }
    }
}
