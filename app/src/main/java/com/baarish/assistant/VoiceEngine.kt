package com.baarish.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class VoiceEngine(private val context: Context) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var pendingDoneCallback: (() -> Unit)? = null
    @Volatile private var cancelled = false

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        applyAndroidSettings()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                val cb = pendingDoneCallback
                pendingDoneCallback = null
                mainHandler.post { if (!cancelled) cb?.invoke() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val cb = pendingDoneCallback
                pendingDoneCallback = null
                mainHandler.post { if (!cancelled) cb?.invoke() }
            }
        })
        ttsReady = true
    }

    fun applyAndroidSettings() {
        val langTag = prefs.getString("speech_lang", "en-IN") ?: "en-IN"
        val loc = Locale.forLanguageTag(langTag)
        val res = tts?.setLanguage(loc)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale.US)
        }
        val savedName = prefs.getString("tts_voice_name", null)
        if (!savedName.isNullOrEmpty()) {
            tts?.voices?.firstOrNull { it.name == savedName }?.let { tts?.voice = it }
        }
        tts?.setSpeechRate(prefs.getFloat("tts_speed", 1.05f))
    }

    fun getAvailableVoices(): List<Voice> {
        return tts?.voices?.filter { it.locale.language == "en" || it.locale.language == "hi" }
            ?.sortedWith(compareBy({ it.locale.country != "IN" }, { it.locale.language }, { it.isNetworkConnectionRequired }, { it.name }))
            ?: emptyList()
    }

    fun previewAndroidVoice(voice: Voice) {
        stop()
        tts?.voice = voice
        tts?.setSpeechRate(prefs.getFloat("tts_speed", 1.05f))
        tts?.speak("Hello, I'm Baarish. What can I do for you?", TextToSpeech.QUEUE_FLUSH, null, "PREVIEW")
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        cancelled = false
        val clean = text.replace("*", "").replace("#", "").replace("`", "").trim()
        if (clean.isEmpty()) {
            mainHandler.post { onDone?.invoke() }
            return
        }

        val elKey = prefs.getString("elevenlabs_key", "")?.trim() ?: ""
        val elVoice = prefs.getString("elevenlabs_voice_id", "")?.trim().orEmpty().ifEmpty { "21m00Tcm4TlvDq8ikWAM" }

        if (elKey.isNotEmpty()) {
            speakWithElevenLabs(clean, elKey, elVoice, onDone)
        } else {
            speakWithAndroidTts(clean, onDone)
        }
    }

    private fun speakWithElevenLabs(text: String, apiKey: String, voiceId: String, onDone: (() -> Unit)?) {
        Thread {
            try {
                val url = URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("xi-api-key", apiKey)
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "audio/mpeg")
                    connectTimeout = 8000
                    readTimeout = 15000
                    doOutput = true
                }
                val body = JSONObject()
                    .put("text", text)
                    .put("model_id", "eleven_flash_v2_5")
                    .put("voice_settings", JSONObject().put("stability", 0.45).put("similarity_boost", 0.8))

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }

                if (conn.responseCode in 200..299 && !cancelled) {
                    context.cacheDir.listFiles { f -> f.name.startsWith("el_tts_") }?.forEach { it.delete() }
                    val outFile = File(context.cacheDir, "el_tts_${System.currentTimeMillis()}.mp3")
                    conn.inputStream.use { input ->
                        FileOutputStream(outFile).use { output -> input.copyTo(output) }
                    }
                    conn.disconnect()

                    mainHandler.post {
                        if (cancelled) return@post
                        playAudioFile(outFile, text, onDone)
                    }
                } else {
                    conn.disconnect()
                    speakWithAndroidTts(text, onDone)
                }
            } catch (_: Exception) {
                speakWithAndroidTts(text, onDone)
            }
        }.start()
    }

    private fun playAudioFile(file: File, fallbackText: String, onDone: (() -> Unit)?) {
        releaseMediaPlayer()
        try {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    releaseMediaPlayer()
                    if (!cancelled) mainHandler.post { onDone?.invoke() }
                }
                setOnErrorListener { _, _, _ ->
                    releaseMediaPlayer()
                    speakWithAndroidTts(fallbackText, onDone)
                    true
                }
                prepare()
                start()
            }
        } catch (_: Exception) {
            speakWithAndroidTts(fallbackText, onDone)
        }
    }

    private fun speakWithAndroidTts(text: String, onDone: (() -> Unit)?) {
        mainHandler.post {
            if (cancelled) return@post
            if (!ttsReady) {
                onDone?.invoke()
                return@post
            }
            applyAndroidSettings()
            pendingDoneCallback = onDone
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "TTS_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        cancelled = true
        pendingDoneCallback = null
        try { tts?.stop() } catch (_: Exception) {}
        releaseMediaPlayer()
    }

    private fun releaseMediaPlayer() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
    }

    fun shutdown() {
        stop()
        try { tts?.shutdown() } catch (_: Exception) {}
    }
}
