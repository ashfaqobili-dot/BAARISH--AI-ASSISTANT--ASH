package com.baarish.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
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
        val res = tts?.setLanguage(Locale.forLanguageTag(langTag))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) tts?.setLanguage(Locale.US)

        val gender = prefs.getString("voice_gender", "female") ?: "female"
        val speed = prefs.getFloat("tts_speed", 1.05f)
        tts?.setSpeechRate(speed)
        tts?.setPitch(if (gender == "male") 0.88f else 1.06f)
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        cancelled = false
        val clean = text.replace("*", "").replace("#", "").replace("`", "").trim()
        if (clean.isEmpty()) { mainHandler.post { onDone?.invoke() }; return }

        val geminiKey = prefs.getString("key_gemini", null)?.takeIf { it.isNotEmpty() }
            ?: (prefs.getString("gemini_key", "") ?: "").takeIf { it.startsWith("AIza") } ?: ""

        if (geminiKey.isNotEmpty()) {
            val gender = prefs.getString("voice_gender", "female") ?: "female"
            val voiceName = if (gender == "male") "Charon" else "Aoede"
            speakWithGeminiTts(clean, geminiKey, voiceName, onDone)
        } else {
            speakWithAndroidTts(clean, onDone)
        }
    }

    private fun speakWithGeminiTts(text: String, apiKey: String, voiceName: String, onDone: (() -> Unit)?) {
        Thread {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash-lite-tts:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 8000; readTimeout = 15000; doOutput = true
                }
                val speechCfg = JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voiceName)))
                val genCfg = JSONObject().put("responseModalities", JSONArray().put("AUDIO")).put("speechConfig", speechCfg)
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", text)))))
                    .put("generationConfig", genCfg)

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }

                if (conn.responseCode in 200..299 && !cancelled) {
                    val respText = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                    conn.disconnect()
                    val parts = JSONObject(respText).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                    var b64Audio: String? = null
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val inline = parts.getJSONObject(i).optJSONObject("inlineData")
                            if (inline != null && inline.optString("mimeType").startsWith("audio/")) {
                                b64Audio = inline.optString("data"); break
                            }
                        }
                    }
                    if (!b64Audio.isNullOrEmpty() && !cancelled) {
                        val rawBytes = Base64.decode(b64Audio, Base64.DEFAULT)
                        val wavBytes = ensureWavBytes(rawBytes, 24000)
                        context.cacheDir.listFiles { f -> f.name.startsWith("gm_tts_") }?.forEach { it.delete() }
                        val outFile = File(context.cacheDir, "gm_tts_${System.currentTimeMillis()}.wav")
                        FileOutputStream(outFile).use { it.write(wavBytes) }
                        mainHandler.post { if (!cancelled) playAudioFile(outFile, text, onDone) }
                        return@Thread
                    }
                } else conn.disconnect()
            } catch (_: Exception) {}
            speakWithAndroidTts(text, onDone)
        }.start()
    }

    private fun ensureWavBytes(raw: ByteArray, rate: Int): ByteArray {
        if (raw.size >= 12 && raw[0] == 'R'.code.toByte() && raw[1] == 'I'.code.toByte() && raw[2] == 'F'.code.toByte() && raw[3] == 'F'.code.toByte()) return raw
        val dataLen = raw.size; val totalLen = dataLen + 36; val byteRate = rate * 2
        val h = ByteArray(44)
        "RIFF".toByteArray().copyInto(h, 0)
        h[4] = (totalLen and 0xff).toByte(); h[5] = ((totalLen shr 8) and 0xff).toByte()
        h[6] = ((totalLen shr 16) and 0xff).toByte(); h[7] = ((totalLen shr 24) and 0xff).toByte()
        "WAVEfmt ".toByteArray().copyInto(h, 8)
        h[16] = 16; h[20] = 1; h[22] = 1
        h[24] = (rate and 0xff).toByte(); h[25] = ((rate shr 8) and 0xff).toByte()
        h[26] = ((rate shr 16) and 0xff).toByte(); h[27] = ((rate shr 24) and 0xff).toByte()
        h[28] = (byteRate and 0xff).toByte(); h[29] = ((byteRate shr 8) and 0xff).toByte()
        h[30] = ((byteRate shr 16) and 0xff).toByte(); h[31] = ((byteRate shr 24) and 0xff).toByte()
        h[32] = 2; h[34] = 16
        "data".toByteArray().copyInto(h, 36)
        h[40] = (dataLen and 0xff).toByte(); h[41] = ((dataLen shr 8) and 0xff).toByte()
        h[42] = ((dataLen shr 16) and 0xff).toByte(); h[43] = ((dataLen shr 24) and 0xff).toByte()
        return h + raw
    }

    private fun playAudioFile(file: File, fallbackText: String, onDone: (() -> Unit)?) {
        releaseMediaPlayer()
        try {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(file.absolutePath)
                setOnCompletionListener { releaseMediaPlayer(); if (!cancelled) mainHandler.post { onDone?.invoke() } }
                setOnErrorListener { _, _, _ -> releaseMediaPlayer(); speakWithAndroidTts(fallbackText, onDone); true }
                prepare(); start()
            }
        } catch (_: Exception) { speakWithAndroidTts(fallbackText, onDone) }
    }

    private fun speakWithAndroidTts(text: String, onDone: (() -> Unit)?) {
        mainHandler.post {
            if (cancelled) return@post
            if (!ttsReady) { onDone?.invoke(); return@post }
            applyAndroidSettings()
            pendingDoneCallback = onDone
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "TTS_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        cancelled = true; pendingDoneCallback = null
        try { tts?.stop() } catch (_: Exception) {}
        releaseMediaPlayer()
    }

    private fun releaseMediaPlayer() {
        try { mediaPlayer?.stop(); mediaPlayer?.release() } catch (_: Exception) {} finally { mediaPlayer = null }
    }

    fun shutdown() { stop(); try { tts?.shutdown() } catch (_: Exception) {} }
}
