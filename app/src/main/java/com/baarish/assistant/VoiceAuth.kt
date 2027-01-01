package com.baarish.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object VoiceAuth {

  private const val N_FFT = 512
  private const val SR = 16000
  private const val N_MELS = 24
  private const val N_CEPS = 15
  private const val FRAME_SIZE = 400
  private const val FRAME_HOP = 160
  private const val DEFAULT_THRESH = 0.80f

  private val mh = Handler(Looper.getMainLooper())
  private val win = FloatArray(FRAME_SIZE) { i -> (0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SIZE - 1))).toFloat() }

  private val melFb: Array<FloatArray> by lazy {
    fun hzToMel(hz: Double) = 2595.0 * log10(1.0 + hz / 700.0)
    fun melToHz(mel: Double) = 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0)
    val mMin = hzToMel(80.0); val mMax = hzToMel(7600.0)
    val bins = IntArray(N_MELS + 2) { i ->
      val m = mMin + (mMax - mMin) * i / (N_MELS + 1)
      floor((N_FFT + 1) * melToHz(m) / SR).toInt().coerceIn(0, N_FFT / 2)
    }
    Array(N_MELS) { m ->
      FloatArray(N_FFT / 2 + 1) { k ->
        val l = bins[m]; val c = bins[m + 1]; val r = bins[m + 2]
        when {
          k in l until c && c > l -> (k - l).toFloat() / (c - l)
          k in c until r && r > c -> (r - k).toFloat() / (r - c)
          else -> 0f
        }
      }
    }
  }

  private val dctMat: Array<FloatArray> by lazy {
    Array(N_CEPS) { c ->
      FloatArray(N_MELS) { m -> cos(PI / N_MELS * (c + 1) * (m + 0.5)).toFloat() }
    }
  }

  fun isEnabled(c: Context): Boolean =
    c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getBoolean("voice_id_enabled", false) && loadEmbedding(c) != null

  fun setEnabled(c: Context, on: Boolean) {
    c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("voice_id_enabled", on).apply()
  }

  fun clearProfile(c: Context) {
    c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit()
      .remove("voice_embedding").putBoolean("voice_id_enabled", false).apply()
  }

  private fun saveEmbedding(c: Context, vec: FloatArray) {
    val arr = JSONArray(); vec.forEach { arr.put(it.toDouble()) }
    c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit()
      .putString("voice_embedding", arr.toString())
      .putBoolean("voice_id_enabled", true).apply()
  }

  private fun loadEmbedding(c: Context): FloatArray? {
    val s = c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("voice_embedding", null) ?: return null
    return try {
      val arr = JSONArray(s)
      FloatArray(arr.length()) { i -> arr.getDouble(i).toFloat() }
    } catch (_: Exception) { null }
  }private fun fftPower512(frame: FloatArray): FloatArray {
    val re = FloatArray(N_FFT); val im = FloatArray(N_FFT)
    for (i in 0 until FRAME_SIZE) re[i] = frame[i] * win[i]
    var j = 0
    for (i in 1 until N_FFT) {
      var bit = N_FFT shr 1
      while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
      j = j xor bit
      if (i < j) { val tr = re[i]; re[i] = re[j]; re[j] = tr }
    }
    var len = 2
    while (len <= N_FFT) {
      val ang = -2.0 * PI / len
      val wRe = cos(ang); val wIm = sin(ang)
      val half = len shr 1
      var i = 0
      while (i < N_FFT) {
        var uRe = 1.0; var uIm = 0.0
        for (k in 0 until half) {
          val i1 = i + k; val i2 = i1 + half
          val tRe = uRe * re[i2] - uIm * im[i2]
          val tIm = uRe * im[i2] + uIm * re[i2]
          re[i2] = (re[i1] - tRe).toFloat(); im[i2] = (im[i1] - tIm).toFloat()
          re[i1] = (re[i1] + tRe).toFloat(); im[i1] = (im[i1] + tIm).toFloat()
          val nextRe = uRe * wRe - uIm * wIm
          uIm = uRe * wIm + uIm * wRe; uRe = nextRe
        }
        i += len
      }
      len = len shl 1
    }
    return FloatArray(N_FFT / 2 + 1) { k -> re[k] * re[k] + im[k] * im[k] }
  }

  fun extractEmbedding(pcm: ShortArray): FloatArray? {
    if (pcm.size < 1600) return null
    val rmsList = ArrayList<Float>()
    val frame = FloatArray(FRAME_SIZE)
    var pos = 0
    while (pos + FRAME_SIZE <= pcm.size) {
      var sum = 0.0
      for (i in 0 until FRAME_SIZE) {
        val v = pcm[pos + i] / 32768.0
        sum += v * v
      }
      rmsList.add(sqrt(sum / FRAME_SIZE).toFloat())
      pos += FRAME_HOP
    }
    if (rmsList.isEmpty()) return null
    val gate = max(0.012f, (rmsList.maxOrNull() ?: 0f) * 0.14f)
    val cepsList = ArrayList<FloatArray>()
    pos = 0; var idx = 0
    while (pos + FRAME_SIZE <= pcm.size) {
      if (rmsList[idx] >= gate) {
        for (i in 0 until FRAME_SIZE) frame[i] = pcm[pos + i] / 32768f
        val pwr = fftPower512(frame)
        val mel = FloatArray(N_MELS) { m ->
          var s = 0f; val fb = melFb[m]
          for (k in fb.indices) s += fb[k] * pwr[k]
          ln(max(1e-9f, s))
        }
        val ceps = FloatArray(N_CEPS) { c ->
          var s = 0f; val dc = dctMat[c]
          for (m in 0 until N_MELS) s += dc[m] * mel[m]
          s
        }
        cepsList.add(ceps)
      }
      pos += FRAME_HOP; idx++
    }
    if (cepsList.size < 8) return null
    val dim = N_CEPS * 2
    val out = FloatArray(dim)
    val n = cepsList.size.toFloat()
    for (c in 0 until N_CEPS) {
      var mean = 0f
      for (v in cepsList) mean += v[c]
      mean /= n
      var varSum = 0f
      for (v in cepsList) { val d = v[c] - mean; varSum += d * d }
      out[c] = mean
      out[N_CEPS + c] = sqrt(varSum / n) * 0.5f
    }
    var norm = 0f
    for (x in out) norm += x * x
    norm = sqrt(norm)
    if (norm <= 1e-8f) return null
    for (i in out.indices) out[i] /= norm
    return out
  }

  fun enrollSamples(c: Context, samples: List<ShortArray>): Boolean {
    val vecs = samples.mapNotNull { extractEmbedding(it) }
    if (vecs.size < 2) return false
    val dim = vecs[0].size
    val avg = FloatArray(dim)
    for (v in vecs) for (i in 0 until dim) avg[i] += v[i]
    var norm = 0f
    for (x in avg) norm += x * x
    norm = sqrt(norm)
    if (norm <= 1e-8f) return false
    for (i in 0 until dim) avg[i] /= norm
    saveEmbedding(c, avg)
    return true
  }

  fun verifyPcm(c: Context, pcm: ShortArray): Pair<Boolean, Int> {
    val owner = loadEmbedding(c) ?: return true to 100
    val vec = extractEmbedding(pcm) ?: return false to 0
    var dot = 0f
    for (i in owner.indices) dot += owner[i] * vec[i]
    val sim = min(1f, max(0f, dot))
    val thresh = c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getFloat("voice_id_thresh", DEFAULT_THRESH)
    return (sim >= thresh) to (sim * 100f).toInt()
  }
  private fun record2Sec(c: Context): ShortArray? {
    if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null
    val total = SR * 2
    val minBuf = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
    var rec: AudioRecord? = null
    return try {
      rec = AudioRecord(MediaRecorder.AudioSource.MIC, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
      if (rec.state != AudioRecord.STATE_INITIALIZED) return null
      val out = ShortArray(total); var read = 0
      rec.startRecording()
      while (read < total) {
        val n = rec.read(out, read, min(1024, total - read))
        if (n > 0) read += n else break
      }
      out
    } catch (_: Exception) { null } finally {
      try { rec?.stop() } catch (_: Exception) {}
      try { rec?.release() } catch (_: Exception) {}
    }
  }

  fun showEnrollDialog(activity: Activity, onChanged: (() -> Unit)? = null) {
    val wasRunning = BaarishService.isRunning
    if (wasRunning) activity.startService(Intent(activity, BaarishService::class.java).apply { action = BaarishService.ACTION_PAUSE })

    val lines = listOf(
      "Hey Rain, are you online?",
      "Baarish, open my WhatsApp",
      "This is my personal voice"
    )
    val captured = ArrayList<ShortArray>()
    var step = 0

    val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 24) }
    val statusTv = TextView(activity).apply {
      text = if (isEnabled(activity)) "✅ Voice ID is ACTIVE (Only your voice wakes Baarish)" else "Speak 3 short lines so Baarish locks onto YOUR voice only."
      textSize = 14f; setTextColor(Color.parseColor("#CBD5E1")); setPadding(0, 0, 0, 20)
    }
    val promptTv = TextView(activity).apply {
      text = "Line 1 of 3:\n\"${lines[0]}\""
      textSize = 16f; setTextColor(Color.parseColor("#38BDF8")); setPadding(0, 0, 0, 24)
    }
    val recBtn = Button(activity).apply { text = "🎙️ Hold & Speak Line 1 (2 sec)"; isAllCaps = false }
    val testBtn = Button(activity).apply { text = "🧪 Test My Voice Match"; isAllCaps = false; isEnabled = isEnabled(activity) }

    box.addView(statusTv); box.addView(promptTv); box.addView(recBtn); box.addView(testBtn)

    recBtn.setOnClickListener {
      recBtn.isEnabled = false; recBtn.text = "🎙️ Listening (speak now)..."
      Thread {
        val pcm = record2Sec(activity)
        val ok = pcm != null && extractEmbedding(pcm) != null
        mh.post {
          if (ok && pcm != null) {
            captured.add(pcm); step++
            if (step < 3) {
              promptTv.text = "Line ${step + 1} of 3:\n\"${lines[step]}\""
              recBtn.text = "🎙️ Tap & Speak Line ${step + 1} (2 sec)"; recBtn.isEnabled = true
              statusTv.text = "✅ Line $step/3 captured!"
            } else {
              val saved = enrollSamples(activity, captured)
              statusTv.text = if (saved) "🎉 Voiceprint Saved Locally! Only your voice will wake Baarish." else "❌ Failed, try again louder."
              promptTv.text = if (saved) "Voice ID: ACTIVE ✅" else promptTv.text
              recBtn.text = "Re-enroll 3 Lines"; recBtn.isEnabled = true
              captured.clear(); step = 0; testBtn.isEnabled = saved; onChanged?.invoke()
            }
          } else {
            statusTv.text = "⚠️ Didn't hear enough voice. Speak clearly and tap again."
            recBtn.text = "🎙️ Retry Line ${step + 1}"; recBtn.isEnabled = true
          }
        }
      }.start()
    }

    testBtn.setOnClickListener {
      testBtn.isEnabled = false; testBtn.text = "🎙️ Listening (2 sec)..."
      Thread {
        val pcm = record2Sec(activity)
        val (ok, pct) = if (pcm != null) verifyPcm(activity, pcm) else (false to 0)
        mh.post {
          statusTv.text = if (ok) "✅ Voiceprint Match: $pct% — Verified!" else "❌ Voiceprint Match: $pct% — Rejected!"
          testBtn.text = "🧪 Test My Voice Match"; testBtn.isEnabled = true
        }
      }.start()
    }

    AlertDialog.Builder(activity)
      .setTitle("🎙️ My Voice Only (Voice ID)")
      .setView(box)
      .setNeutralButton("Turn Off") { _, _ ->
        clearProfile(activity); Toast.makeText(activity, "Voice ID turned off.", Toast.LENGTH_SHORT).show(); onChanged?.invoke()
      }
      .setPositiveButton("Done", null)
      .setOnDismissListener {
        if (wasRunning) activity.startService(Intent(activity, BaarishService::class.java).apply { action = BaarishService.ACTION_RESUME })
      }
      .show()
  }
}
  
  
