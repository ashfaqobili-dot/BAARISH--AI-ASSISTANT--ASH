package com.baarish.assistant

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AppUpdater {

  private const val REPO = "ashfaqobili-dot/BAARISH--AI-ASSISTANT--ASH"
  private val mh = Handler(Looper.getMainLooper())

  fun check(activity: AppCompatActivity, manual: Boolean = false) {
    Thread {
      try {
        val currentVer = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "1.0"
        val release = fetchLatestRelease() ?: run {
          if (manual) mh.post { Toast.makeText(activity, "You're on the latest version (v$currentVer).", Toast.LENGTH_SHORT).show() }
          return@Thread
        }
        val tag = release.optString("tag_name", "").trim().removePrefix("v").removePrefix("V")
        val notes = release.optString("body", "Bug fixes & new AI features.").ifBlank { "Bug fixes & new AI features." }
        val apkUrl = findApkUrl(release.optJSONArray("assets"))

        if (tag.isNotEmpty() && apkUrl != null && compareVersions(tag, currentVer) > 0) {
          mh.post {
            if (!activity.isFinishing && !activity.isDestroyed) {
              showUpdateDialog(activity, currentVer, tag, notes, apkUrl)
            }
          }
        } else if (manual) {
          mh.post { Toast.makeText(activity, "Baarish v$currentVer is up to date!", Toast.LENGTH_SHORT).show() }
        }
      } catch (_: Exception) {
        if (manual) mh.post { Toast.makeText(activity, "Could not check for updates.", Toast.LENGTH_SHORT).show() }
      }
    }.start()
  }

  private fun fetchLatestRelease(): JSONObject? {
    val latest = httpGet("https://api.github.com/repos/$REPO/releases/latest")
    if (latest != null) return JSONObject(latest)
    val listStr = httpGet("https://api.github.com/repos/$REPO/releases?per_page=1") ?: return null
    val arr = JSONArray(listStr)
    return if (arr.length() > 0) arr.optJSONObject(0) else null
  }

  private fun httpGet(urlStr: String): String? {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
      setRequestProperty("Accept", "application/vnd.github+json")
      setRequestProperty("User-Agent", "Baarish-Android")
      connectTimeout = 8000; readTimeout = 10000
    }
    return try {
      if (conn.responseCode in 200..299) BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() } else null
    } finally { conn.disconnect() }
  }
  private fun findApkUrl(assets: JSONArray?): String? {
    if (assets == null) return null
    for (i in 0 until assets.length()) {
      val a = assets.optJSONObject(i) ?: continue
      val name = a.optString("name", "").lowercase()
      val url = a.optString("browser_download_url", "")
      if (name.endsWith(".apk") && url.isNotEmpty()) return url
    }
    return null
  }

  private fun compareVersions(a: String, b: String): Int {
    val pa = a.split(".").map { it.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0 }
    val pb = b.split(".").map { it.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0 }
    val len = maxOf(pa.size, pb.size)
    for (i in 0 until len) {
      val va = pa.getOrElse(i) { 0 }; val vb = pb.getOrElse(i) { 0 }
      if (va != vb) return va.compareTo(vb)
    }
    return 0
  }

  private fun showUpdateDialog(activity: AppCompatActivity, cur: String, next: String, notes: String, apkUrl: String) {
    AlertDialog.Builder(activity)
      .setTitle("🚀 Update Available (v$next)")
      .setMessage("Installed: v$cur\nNew version: v$next\n\nWhat's new:\n${notes.take(400)}")
      .setPositiveButton("Update Now") { _, _ -> startDownload(activity, apkUrl) }
      .setNegativeButton("Later", null)
      .show()
  }

  private fun startDownload(activity: AppCompatActivity, apkUrl: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
      Toast.makeText(activity, "Allow 'Install unknown apps' for Baarish, then tap Update again.", Toast.LENGTH_LONG).show()
      activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
      return
    }
    val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 32) }
    val txt = TextView(activity).apply { text = "Downloading Baarish update... 0%" }
    val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
    box.addView(txt); box.addView(bar)
    val progDlg = AlertDialog.Builder(activity).setTitle("Updating Baarish").setView(box).setCancelable(false).show()

    Thread {
      try {
        val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "baarish_update.apk").apply { if (exists()) delete() }
        val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
          setRequestProperty("User-Agent", "Baarish-Android"); connectTimeout = 12000; readTimeout = 30000
        }
        val total = conn.contentLengthLong.coerceAtLeast(1L)
        conn.inputStream.use { inp ->
          FileOutputStream(outFile).use { out ->
            val buf = ByteArray(8192); var done = 0L
            while (true) {
              val n = inp.read(buf); if (n <= 0) break
              out.write(buf, 0, n); done += n
              val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
              mh.post { bar.progress = pct; txt.text = "Downloading update... $pct%" }
            }
          }
        }
        conn.disconnect()
        mh.post {
          try { progDlg.dismiss() } catch (_: Exception) {}
          val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", outFile)
          val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
          }
          activity.startActivity(install)
        }
      } catch (e: Exception) {
        mh.post {
          try { progDlg.dismiss() } catch (_: Exception) {}
          Toast.makeText(activity, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
      }
    }.start()
  }
}
  
