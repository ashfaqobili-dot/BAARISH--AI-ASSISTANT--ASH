package com.baarish.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class VoiceEngine(private val context: Context) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ttsReady = false
    private var pendingDoneCallback: (() -> Unit)? = null
    @Volatile private var cancelled = false

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        applyAndroidSettings()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                val cb = pendingDoneCallback; pendingDoneCallback = null
                mainHandler.post { if (!cancelled) cb?.invoke() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val cb = pendingDoneCallback; pendingDoneCallback = null
                mainHandler.post { if (!cancelled) cb?.invoke() }
            }
        })
        ttsReady = true
    }

    fun applyAndroidSettings() {
        val langTag = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
        val loc = Locale.forLanguageTag(langTag)
        val res = tts?.setLanguage(loc)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale.US)

        val gender = prefs.getString("voice_gender", "female") ?: "female"
        val speed = prefs.getFloat("tts_speed", 1.08f)

        val matchingVoices = tts?.voices?.filter {
            it.locale.language == loc.language && !it.isNetworkConnectionRequired
        }?.sortedBy { it.name } ?: emptyList()

        if (matchingVoices.isNotEmpty()) {
            val picked = if (gender == "male") {
                matchingVoices.firstOrNull { it.name.contains("male", true) || it.name.contains("end", true) || it.name.contains("ene", true) }
                    ?: matchingVoices.last()
            } else {
                matchingVoices.firstOrNull { it.name.contains("female", true) || it.name.contains("enc", true) || it.name.contains("ena", true) }
                    ?: matchingVoices.first()
            }
            tts?.voice = picked
        }

        tts?.setSpeechRate(speed)
        tts?.setPitch(if (gender == "male") 0.85f else 1.08f)
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        cancelled = false
        val clean = text.replace("*", "").replace("#", "").replace("`", "").trim()
        if (clean.isEmpty()) { mainHandler.post { onDone?.invoke() }; return }

        mainHandler.post {
            if (cancelled) return@post
            if (!ttsReady) { onDone?.invoke(); return@post }
            applyAndroidSettings()
            pendingDoneCallback = onDone
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "TTS_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        cancelled = true
        pendingDoneCallback = null
        try { tts?.stop() } catch (_: Exception) {}
    }

    fun shutdown() {
        stop()
        try { tts?.shutdown() } catch (_: Exception) {}
    }
}
