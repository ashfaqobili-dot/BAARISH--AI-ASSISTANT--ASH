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
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskListener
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
    const val ACTION_REMINDER = "com.baarish.assistant.REMINDER"
    const val ACTION_INCOMING_CALL = "com.baarish.assistant.INCOMING_CALL"
    const val ACTION_CALL_ENDED = "com.baarish.assistant.CALL_ENDED"
    @Volatile var isRunning = false
    @Volatile var lastHeardDebug = "Waiting..."
  }

  private val mh = Handler(Looper.getMainLooper())
  private var model: Model? = null
  private var voskSvc: SpeechService? = null
  private var stt: SpeechRecognizer? = null
  private lateinit var gemini: GeminiHelper
  private lateinit var offlineTools: PhoneTools
  private lateinit var voice: VoiceEngine
  private var wm: WindowManager? = null
  private var edgeView: EdgeGlowView? = null
  private var edgeParams: WindowManager.LayoutParams? = null
  private var popGirl: AnimePopupView? = null
  @Volatile private var waking = false
  @Volatile private var inOverlay = false
  @Volatile private var wakeRunning = false
  private var wakeThread: Thread? = null
  private val ringLock = Any()
  private val pcmRing = ShortArray(35200)
  private var ringPos = 0
  private var strangerCooldownUntil = 0L
  private var inCallScreen = false
  private var awaitingCallMsg = false
  private var pendingCallTarget = ""
  private var sttBusyCount = 0
  private var voskRetryCount = 0
  private var sttBrokenInBg = false
  private var listenStartTs = 0L
  private var silCnt = 0
  private var lastNotif = 0L

  private val vListener = object : VoskListener {
    override fun onPartialResult(h: String?) { try { checkWake(h, "partial", false) } catch (_: Throwable) {} }
    override fun onResult(h: String?) { try { checkWake(h, "text", true) } catch (_: Throwable) {} }
    override fun onFinalResult(h: String?) { try { checkWake(h, "text", true) } catch (_: Throwable) {} }
    override fun onError(e: Exception?) {
      stopVosk(); setNotif("Mic retrying...")
      if (isRunning && !waking && !inOverlay) mh.postDelayed({ startVosk() }, 900)
    }
    override fun onTimeout() {}
  }
  private val cmdVoskListener = object : VoskListener {
    override fun onPartialResult(h: String?) {
      if (!h.isNullOrEmpty() && try { JSONObject(h).optString("partial", "").isNotBlank() } catch (_: Exception) { false }) silCnt = 0
    }
    override fun onResult(h: String?) = handleVoskCmd(h)
    override fun onFinalResult(h: String?) = handleVoskCmd(h)
    override fun onError(e: Exception?) {
      stopVosk()
      if (inOverlay) {
        silCnt++; if (silCnt >= 3) { inOverlay = false; speakBg("Going back to sleep.", true) } else mh.postDelayed({ listenVoskOffline() }, 400)
      }
    }
    override fun onTimeout() {}
  }

  override fun onCreate() {
    super.onCreate()
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("bg_ch", "Baarish Listener", NotificationManager.IMPORTANCE_LOW))
    nm.createNotificationChannel(NotificationChannel("wk_ch", "Baarish Wake", NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
    gemini = GeminiHelper(this)
    offlineTools = PhoneTools(this)
    voice = VoiceEngine(this).apply { onSpeechWord = { popGirl?.pulseMouth() } }
    wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> { isRunning = false; endOverlay(); stopVosk(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
      ACTION_PAUSE -> { endOverlay(); stopVosk(); return START_STICKY }
      ACTION_RESUME -> { waking = false; inCallScreen = false; awaitingCallMsg = false; if (!inOverlay) startVosk(); return START_STICKY }
      ACTION_CALL_ENDED -> { if (inCallScreen && !awaitingCallMsg) finishOverlay(); return START_STICKY }
      ACTION_INCOMING_CALL -> {
        val rawNum = intent.getStringExtra("caller_number") ?: ""
        val who = CallScreener.resolveCallerName(this, rawNum)
        val n = mkNotif("Incoming call: $who")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(101, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(101, n)
        isRunning = true; waking = true; stopVosk()
        if (Settings.canDrawOverlays(this)) {
          mh.post {
            inOverlay = true; inCallScreen = true; awaitingCallMsg = false; pendingCallTarget = who; silCnt = 0
            showGirlOverlay(); setEmotion("CARING")
            speakBg("Incoming call from $who. Pick up, or reject and leave a message?", false)
          }
        }
        return START_STICKY
      }
      ACTION_REMINDER -> {
        val isMorning = intent.getBooleanExtra("morning_briefing", false)
        val prompt = intent.getStringExtra("reminder_prompt") ?: "You have a reminder."
        val n = mkNotif(if (isMorning) "Good morning briefing..." else "Reminder active...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(101, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(101, n)
        isRunning = true; waking = true; stopVosk()
        if (Settings.canDrawOverlays(this)) {
          mh.post {
            inOverlay = true; inCallScreen = false; silCnt = 0; showGirlOverlay(); setEmotion("CARING")
            if (isMorning) {
              setState("THINKING")
              Thread {
                val brief = try { UniqueTools.dailyBriefing(this@BaarishService, "", isOnline()) } catch (_: Exception) { "Time to start your day!" }
                mh.post { if (inOverlay) speakBg("Good morning! $brief Should I start your morning music on Spotify or NepTune?", false) }
              }.start()
            } else speakBg(prompt, false)
          }
        } else launchFull()
        return START_STICKY
      }
      else -> {
        val n = mkNotif("Starting 'Rain / Ash / Baby / Bro / Hi'...")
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

  private fun snapshotRing(): ShortArray = synchronized(ringLock) {
    val out = ShortArray(pcmRing.size)
    val tail = pcmRing.size - ringPos
    System.arraycopy(pcmRing, ringPos, out, 0, tail)
    System.arraycopy(pcmRing, 0, out, tail, ringPos)
    out
  }

  @Synchronized private fun startVosk() {
    val m = model ?: return
    if (voskSvc != null || wakeRunning || inOverlay) return
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
    if (!VoiceAuth.isEnabled(this)) {
      try { voskSvc = SpeechService(Recognizer(m, 16000.0f), 16000.0f).apply { startListening(vListener) }; setNotif("✅ Active: Say 'Rain', 'Ash', 'Baby', 'Bro', or 'Hi'") }
      catch (e: Exception) { setNotif("❌ Mic busy: ${e.message}") }
      return
    }
    wakeRunning = true
    setNotif("🔒 Voice ID Active: Say 'Rain', 'Ash', 'Bro', or 'Hi'")
    wakeThread = Thread {
      var rec: AudioRecord? = null; var voskRec: Recognizer? = null
      try {
        val minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        rec = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
        if (rec.state != AudioRecord.STATE_INITIALIZED) return@Thread
        voskRec = Recognizer(m, 16000.0f)
        val buf = ShortArray(2048)
        rec.startRecording()
        while (wakeRunning && !inOverlay) {
          val n = rec.read(buf, 0, buf.size)
          if (n > 0) {
            synchronized(ringLock) {
              for (i in 0 until n) { pcmRing[ringPos] = buf[i]; ringPos = (ringPos + 1) % pcmRing.size }
            }
            if (voskRec.acceptWaveForm(buf, n)) checkWake(voskRec.result, "text", true)
            else checkWake(voskRec.partialResult, "partial", false)
          }
        }
      } catch (e: Exception) { setNotif("❌ Mic busy: ${e.message}") }
      finally {
        wakeRunning = false
        try { rec?.stop() } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        try { voskRec?.close() } catch (_: Exception) {}
      }
    }.apply { start() }
  }
  @Synchronized private fun stopVosk() {
    wakeRunning = false
    if (Thread.currentThread() !== wakeThread) { try { wakeThread?.join(400) } catch (_: Exception) {} }
    wakeThread = null
    try { voskSvc?.stop(); voskSvc?.shutdown() } catch (_: Exception) {} finally { voskSvc = null }
  }

  private fun checkWake(jsonStr: String?, key: String, isFinal: Boolean) {
    if (jsonStr.isNullOrEmpty() || waking || inOverlay) return
    val txt = try { JSONObject(jsonStr).optString(key, "").trim().lowercase() } catch (_: Exception) { "" }
    if (txt.isEmpty()) return
    lastHeardDebug = txt
    val now = System.currentTimeMillis()
    if (isFinal || now - lastNotif > 1500) { lastNotif = now; setNotif("${if (VoiceAuth.isEnabled(this)) "🔒" else "✅"} Active (Heard: \"$txt\")") }
    val phrases = listOf("hey rain", "hey reign", "hi rain", "hey ash", "hi ash", "ok ash", "hey baby", "ok baby", "hi baby",
      "hey bro", "ok bro", "hi bro", "hi baarish", "hey baarish", "hey barish", "baarish", "barish", "bareesh",
      "bi racial", "biracial", "riches", "bearish", "hey irish")
    val exactWords = setOf("rain", "reign", "rane", "ash", "baby", "babies", "bro", "grow", "pro", "hi")
    if (phrases.any { txt.contains(it) } || txt.split(Regex("\\s+")).any { it in exactWords }) {
      if (VoiceAuth.isEnabled(this)) {
        if (now < strangerCooldownUntil) return
        val (ok, pct) = VoiceAuth.verifyPcm(this, snapshotRing())
        if (!ok) { strangerCooldownUntil = now + 1800L; setNotif("🔒 Ignored other voice ($pct%)"); return }
      }
      triggerWake()
    }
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
  private fun isOnline(): Boolean = try {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  } catch (_: Exception) { true }

  private fun cleanVoskTranscript(raw: String): String {
    var out = raw
      .replace(Regex("\\b(what's up|whats up|what app|what's app|was up|watt app)\\b", RegexOption.IGNORE_CASE), "whatsapp")
      .replace(Regex("\\b(you tube|u tube)\\b", RegexOption.IGNORE_CASE), "youtube")
      .replace(Regex("\\b(insta gram|in sta)\\b", RegexOption.IGNORE_CASE), "instagram")
      .replace(Regex("\\b(g mail|jee mail)\\b", RegexOption.IGNORE_CASE), "gmail")
      .replace(Regex("\\b(spot if i|spot a fly|spotifi)\\b", RegexOption.IGNORE_CASE), "spotify")
      .replace(Regex("\\b(nep tune|neptun)\\b", RegexOption.IGNORE_CASE), "neptune")
      .replace(Regex("\\b(speedy dial|speed isle)\\b", RegexOption.IGNORE_CASE), "speed dial")
    val pairs = listOf(
      "forty five" to "45", "thirty" to "30", "forty" to "40", "fifty" to "50", "sixty" to "60",
      "twenty" to "20", "fifteen" to "15", "twelve" to "12", "eleven" to "11", "ten" to "10",
      "nine" to "9", "eight" to "8", "seven" to "7", "six" to "6", "five" to "5",
      "four" to "4", "three" to "3", "two" to "2", "one" to "1", "zero" to "0"
    )
    for ((w, d) in pairs) out = out.replace(Regex("\\b$w\\b", RegexOption.IGNORE_CASE), d)
    return out
  }

  private fun getKey(): String {
    val p = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val prov = p.getString("active_provider", "gemini") ?: "gemini"
    return p.getString("key_$prov", null)?.takeIf { it.isNotEmpty() } ?: (p.getString("gemini_key", "") ?: "")
  }

  private fun getGreeting(): String {
    val p = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val lang = p.getString("speech_lang", "en-IN") ?: "en-IN"
    val gender = p.getString("voice_gender", "female") ?: "female"
    val uName = p.getString("user_name", "")?.trim() ?: ""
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

  private fun playChime() { try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60).startTone(ToneGenerator.TONE_PROP_ACK, 80) } catch (_: Exception) {} }

  private fun startOverlay() {
    inOverlay = true; inCallScreen = false; awaitingCallMsg = false
    silCnt = 0; sttBusyCount = 0; voskRetryCount = 0; sttBrokenInBg = false
    showGirlOverlay(); setEmotion("CARING")
    speakBg(getGreeting(), false)
  }

  private fun speakBg(text: String, stopAfter: Boolean) {
    val clean = text.replace("*", "").replace("#", "")
    setState("SPEAKING")
    voice.speak(clean, allowBargeIn = false) {
      mh.post { if (stopAfter || !inOverlay) finishOverlay() else listenBg() }
    }
  }
  private fun listenBg() {
    if (!inOverlay) return
    if ((sttBrokenInBg || !isOnline() || !SpeechRecognizer.isRecognitionAvailable(this)) && model != null) {
      mh.postDelayed({ if (inOverlay) listenVoskOffline() }, 250); return
    }
    setState("LISTENING"); playChime()
    mh.postDelayed({
      if (!inOverlay) return@postDelayed
      dropStt(); stopVosk()
      try {
        stt = SpeechRecognizer.createSpeechRecognizer(this).apply {
          setRecognitionListener(object : AndroidSpeechListener {
            override fun onReadyForSpeech(p: Bundle?) { sttBusyCount = 0 }
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(e: Int, p: Bundle?) {}
            override fun onRmsChanged(r: Float) {}
            override fun onEndOfSpeech() { setState("THINKING") }
            override fun onError(err: Int) {
              if (!inOverlay) return
              when (err) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                  silCnt++
                  if (silCnt >= 2) { inOverlay = false; speakBg(if (inCallScreen) "" else "Going back to sleep.", true) }
                  else listenBg()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                  sttBusyCount++
                  if (sttBusyCount <= 2) mh.postDelayed({ listenBg() }, 350)
                  else { sttBrokenInBg = true; listenVoskOffline() }
                }
                else -> {
                  sttBrokenInBg = true
                  if (model != null) listenVoskOffline()
                  else { Toast.makeText(this@BaarishService, "Voice err $err", Toast.LENGTH_SHORT).show(); finishOverlay() }
                }
              }
            }
            override fun onResults(results: Bundle?) {
              if (!inOverlay) return
              sttBusyCount = 0
              val u = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim() ?: ""
              if (u.isEmpty()) { silCnt++; if (silCnt >= 2) { inOverlay = false; speakBg("Going back to sleep.", true) } else listenBg(); return }
              processHeardCommand(u, fromVosk = false)
            }
          })
        }
        val lang = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("speech_lang", "en-IN") ?: "en-IN"
        val ri = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang); putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L); putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        stt?.startListening(ri)
      } catch (_: Exception) {
        sttBrokenInBg = true
        if (model != null) listenVoskOffline() else finishOverlay()
      }
    }, 240)
  }

  private fun listenVoskOffline() {
    if (!inOverlay) return
    val m = model ?: run { speakBg("Offline voice model loading.", true); return }
    dropStt(); stopVosk(); listenStartTs = System.currentTimeMillis(); setState("LISTENING"); setNotif("🎤 Listening (Vosk)...")
    mh.postDelayed({
      if (!inOverlay) return@postDelayed
      try {
        voskSvc = SpeechService(Recognizer(m, 16000.0f), 16000.0f).apply { startListening(cmdVoskListener) }
        voskRetryCount = 0
      } catch (_: Exception) {
        voskRetryCount++
        if (voskRetryCount <= 3) mh.postDelayed({ listenVoskOffline() }, 420)
        else { Toast.makeText(this@BaarishService, "Mic busy — tap Baarish", Toast.LENGTH_SHORT).show(); finishOverlay() }
      }
    }, 380)
  }

  private fun handleVoskCmd(jsonStr: String?) {
    if (!inOverlay || jsonStr.isNullOrEmpty()) return
    val txt = try { JSONObject(jsonStr).optString("text", "").trim() } catch (_: Exception) { "" }
    if (txt.isEmpty()) {
      if (System.currentTimeMillis() - listenStartTs > 3500L) silCnt++
      if (silCnt >= 4) { stopVosk(); inOverlay = false; speakBg("Going back to sleep.", true) }
      return
    }
    stopVosk()
    processHeardCommand(txt, fromVosk = true)
  }
  private fun processHeardCommand(rawU: String, fromVosk: Boolean) {
    if (!inOverlay) return
    val u = if (fromVosk) cleanVoskTranscript(rawU) else rawU
    silCnt = 0; lastHeardDebug = u; setState("THINKING"); setEmotion(GeminiHelper.detectEmotion(u))
    mh.post { Toast.makeText(this, "Heard: \"$u\"", Toast.LENGTH_SHORT).show() }
    val l = u.lowercase()

    if (inCallScreen) {
      if (awaitingCallMsg) {
        awaitingCallMsg = false; inCallScreen = false
        Thread { val res = CallScreener.sendCallReply(this, pendingCallTarget, u); mh.post { if (inOverlay) speakBg(res, true) } }.start()
        return
      }
      if (listOf("pick", "answer", "accept", "receive", "yes").any { l.contains(it) }) {
        inCallScreen = false; CallScreener.answerCall(this); finishOverlay(); return
      }
      if (listOf("reject", "decline", "cut", "busy", "leave", "voice", "message", "tell", "say").any { l.contains(it) }) {
        CallScreener.rejectCall(this)
        val msg = Regex("(?:saying|say|tell him|tell her|tell them|message|that)\\s+(.+)$").find(l)?.groupValues?.get(1)?.trim().orEmpty()
        if (msg.isNotEmpty()) {
          inCallScreen = false
          Thread { val res = CallScreener.sendCallReply(this, pendingCallTarget, msg); mh.post { if (inOverlay) speakBg(res, true) } }.start()
        } else {
          awaitingCallMsg = true
          speakBg("Call rejected. What message should I send to $pendingCallTarget?", false)
        }
        return
      }
    }

    if (l in listOf("bye", "goodbye", "stop", "exit", "no", "nothing", "that's all", "thats all") || l.contains("bye baarish") || l.contains("no thanks")) {
      inOverlay = false; speakBg("Okay, call me anytime!", true); return
    }
    val key = getKey()
    val prefs = getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val hasAnyKey = key.isNotEmpty() || listOf("key_groq", "key_gemini", "key_openrouter", "key_claude", "key_nvidia").any { !prefs.getString(it, null).isNullOrEmpty() }
    Thread {
      try {
        val rawReply = if (hasAnyKey && isOnline()) gemini.sendMessage(key, u)
        else offlineTools.tryDirectFallback(u)
          ?: offlineTools.brain.recallOffline(u)
          ?: "I'm offline right now, but I can call, speed dial, open apps, play music, or set timers."
        val closeAfter = rawReply.startsWith("Calling ")
        val finalReply = if (!closeAfter && !rawReply.contains("?") && (rawReply.startsWith("Opened ") || rawReply.startsWith("Sent ") || rawReply.startsWith("Playing "))) {
          "$rawReply Anything else I can do?"
        } else rawReply
        mh.post {
          if (inOverlay) {
            setEmotion(GeminiHelper.detectEmotion("$u $finalReply"))
            if (finalReply.startsWith("AI error")) Toast.makeText(this@BaarishService, finalReply, Toast.LENGTH_SHORT).show()
            speakBg(finalReply, closeAfter)
          }
        }
      } catch (t: Throwable) {
        val msg = "${t.javaClass.simpleName}: ${t.localizedMessage ?: "failed"}"
        prefs.edit().putString("last_crash", msg).apply()
        mh.post { Toast.makeText(this@BaarishService, "Err: $msg", Toast.LENGTH_LONG).show(); if (inOverlay) speakBg("Sorry, something went wrong.", false) }
      }
    }.start()
  }
  private fun finishOverlay() { endOverlay(); waking = false; inCallScreen = false; awaitingCallMsg = false; if (isRunning) startVosk() }
  private fun endOverlay() { inOverlay = false; voice.stop(); dropStt(); stopVosk(); hideGirlOverlay() }

  private fun showGirlOverlay() {
    if (popGirl != null || !Settings.canDrawOverlays(this)) return
    val d = resources.displayMetrics.density
    if (edgeView == null) {
      val ep = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
      val ev = EdgeGlowView(this); edgeView = ev; edgeParams = ep
      try { wm?.addView(ev, ep) } catch (_: Exception) { edgeView = null; edgeParams = null }
    }
    val sz = (128 * d).toInt()
    val p = WindowManager.LayoutParams(sz, sz, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; x = 0; y = (24 * d).toInt() }
    val girl = AnimePopupView(this)
    var ix = 0; var iy = 0; var tx = 0f; var ty = 0f; var drag = false
    girl.setOnTouchListener { _, e ->
      when (e.action) {
        MotionEvent.ACTION_DOWN -> { ix = p.x; iy = p.y; tx = e.rawX; ty = e.rawY; drag = false; true }
        MotionEvent.ACTION_MOVE -> {
          val dx = (e.rawX - tx).toInt(); val dy = (ty - e.rawY).toInt()
          if (abs(dx) > 10 || abs(dy) > 10) drag = true
          if (drag) { p.x = ix + dx; p.y = iy + dy; try { wm?.updateViewLayout(girl, p) } catch (_: Exception) {} }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!drag) { if (popGirl?.state == "SPEAKING") { voice.stop(); listenBg() } else finishOverlay() }
          true
        }
        else -> false
      }
    }
    popGirl = girl
    try { wm?.addView(girl, p); setState("LISTENING") } catch (_: Exception) { popGirl = null }
  }
  private fun setState(st: String) {
    mh.post {
      popGirl?.state = st; edgeView?.state = st
      val ev = edgeView; val ep = edgeParams
      if (ev != null && ep != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        try {
          if (st == "THINKING") { ep.flags = ep.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND; ep.blurBehindRadius = 32 }
          else { ep.flags = ep.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv(); ep.blurBehindRadius = 0 }
          wm?.updateViewLayout(ev, ep)
        } catch (_: Exception) {}
      }
    }
  }

  private fun setEmotion(em: String) { mh.post { popGirl?.emotion = em; edgeView?.emotion = em } }
  private fun hideGirlOverlay() {
    mh.post {
      popGirl?.let { try { wm?.removeView(it) } catch (_: Exception) {} }; popGirl = null
      edgeView?.let { try { wm?.removeView(it) } catch (_: Exception) {} }; edgeView = null; edgeParams = null
    }
  }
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
