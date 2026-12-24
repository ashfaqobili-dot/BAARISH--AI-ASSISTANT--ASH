package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.abs

class VoiceEngine(private val context: Context) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ttsReady = false
    private var pendingDoneCallback: (() -> Unit)? = null
    var onSpeechWord: (() -> Unit)? = null
    var onBargeIn: (() -> Unit)? = null

    @Volatile private var cancelled = false
    @Volatile private var bargeRunning = false
    private var bargeThread: Thread? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        applyAndroidSettings(null)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { mainHandler.post { if (!cancelled) onSpeechWord?.invoke() } }
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) { mainHandler.post { if (!cancelled) onSpeechWord?.invoke() } }
            override fun onDone(utteranceId: String?) {
                stopBargeMonitor()
                val cb = pendingDoneCallback; pendingDoneCallback = null
                mainHandler.post { if (!cancelled) cb?.invoke() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                stopBargeMonitor()
                val cb = pendingDoneCallback; pendingDoneCallback = null
                mainHandler.post { if (!cancelled) cb?.invoke() }
            }
        })
        ttsReady = true
    }

    private fun detectLocaleForText(text: String?): Locale {
        if (!text.isNullOrEmpty()) {
            for (ch in text) {
                when (ch.code) {
                    in 0x0900..0x097F -> return Locale("hi", "IN")
                    in 0x0C00..0x0C7F -> return Locale("te", "IN")
                    in 0x0B80..0x0BFF -> return Locale("ta", "IN")
                    in 0x0C80..0x0CFF -> return Locale("kn", "IN")
                    in 0x0D00..0x0D7F -> return Locale("ml", "IN")
                    in 0x0980..0x09FF -> return Locale("bn", "IN")
                    in 0x0600..0x06FF -> return Locale("ur", "PK")
                }
            }
        }
        return Locale.forLanguageTag(prefs.getString("speech_lang", "en-IN") ?: "en-IN")
    }

    private fun isEmotionalTone(text: String?): Boolean {
        val l = text?.lowercase() ?: return false
        val cues = listOf("breath", "here for you", "here with you", "sorry", "heavy", "darling", "jaan", "bangaram", "alone", "rough", "cry", "pain", "proud of you", "hug")
        return cues.any { l.contains(it) }
    }

    fun applyAndroidSettings(sampleText: String? = null) {
        val loc = detectLocaleForText(sampleText)
        val res = tts?.setLanguage(loc)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale.US)

        val gender = prefs.getString("voice_gender", "female") ?: "female"
        val baseSpeed = prefs.getFloat("tts_speed", 1.08f)
        val soft = isEmotionalTone(sampleText)
        val matching = tts?.voices?.filter { it.locale.language == loc.language && !it.isNetworkConnectionRequired }?.sortedBy { it.name } ?: emptyList()

        if (matching.isNotEmpty()) {
            val picked = if (gender == "male") {
                matching.firstOrNull { it.name.contains("male", true) || it.name.contains("end", true) || it.name.contains("ene", true) } ?: matching.last()
            } else {
                matching.firstOrNull { it.name.contains("female", true) || it.name.contains("enc", true) || it.name.contains("ena", true) } ?: matching.first()
            }
            tts?.voice = picked
        }
        tts?.setSpeechRate(if (soft) (baseSpeed * 0.88f).coerceAtLeast(0.85f) else baseSpeed)
        tts?.setPitch(if (gender == "male") 0.85f else if (soft) 1.03f else 1.08f)
    }

    fun speak(text: String, allowBargeIn: Boolean = false, onDone: (() -> Unit)? = null) {
        cancelled = false
        stopBargeMonitor()
        val clean = text.replace("*", "").replace("#", "").replace("`", "").trim()
        if (clean.isEmpty()) { mainHandler.post { onDone?.invoke() }; return }
        mainHandler.post {
            if (cancelled) return@post
            if (!ttsReady) { onDone?.invoke(); return@post }
            applyAndroidSettings(clean)
            pendingDoneCallback = onDone
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "TTS_${System.currentTimeMillis()}")
            if (allowBargeIn && clean.length > 20 && onBargeIn != null) startBargeMonitor()
        }
    }

    private fun startBargeMonitor() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        bargeRunning = true
        bargeThread = Thread {
            var rec: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            try {
                Thread.sleep(550) // Grace period so start of TTS never self-interrupts
                if (!bargeRunning || cancelled) return@Thread
                val minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuf <= 0) return@Thread
                rec = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
                if (rec.state != AudioRecord.STATE_INITIALIZED) return@Thread
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
                }
                rec.startRecording()
                val buf = ShortArray(1024)
                var loudHits = 0
                while (bargeRunning && !cancelled) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0L
                        for (i in 0 until read) sum += abs(buf[i].toInt())
                        val avg = sum / read
                        if (avg > 2600) {
                            loudHits++
                            if (loudHits >= 3) {
                                bargeRunning = false
                                mainHandler.post {
                                    stop()
                                    onBargeIn?.invoke()
                                }
                                break
                            }
                        } else loudHits = 0
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { rec?.stop() } catch (_: Exception) {}
                try { rec?.release() } catch (_: Exception) {}
                try { aec?.release() } catch (_: Exception) {}
            }
        }.apply { start() }
    }

    private fun stopBargeMonitor() {
        bargeRunning = false
    }

    fun stop() {
        cancelled = true; pendingDoneCallback = null; stopBargeMonitor()
        try { tts?.stop() } catch (_: Exception) {}
    }

    fun shutdown() { stop(); try { tts?.shutdown() } catch (_: Exception) {} }
}
