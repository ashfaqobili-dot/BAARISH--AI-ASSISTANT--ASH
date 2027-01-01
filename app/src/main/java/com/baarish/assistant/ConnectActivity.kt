package com.baarish.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class ConnectActivity : AppCompatActivity() {

  private val prefs by lazy { getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }
  private val mainHandler = Handler(Looper.getMainLooper())
  private lateinit var webView: WebView

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    @Suppress("DEPRECATION") window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    webView = WebView(this).apply {
      setBackgroundColor(Color.parseColor("#0f172a"))
      isFocusable = true; isFocusableInTouchMode = true; requestFocus()
      settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.allowFileAccess = true
      addJavascriptInterface(ConnectBridge(), "ConnectBridge")
      loadUrl("file:///android_asset/connect.html")
    }
    setContentView(webView)
  }
  private fun runKeyTest(provider: String, model: String, key: String) {
    if (key.isBlank() || model.isBlank()) {
      webView.evaluateJavascript("window.onKeyTestResult(false, 'Enter model and key')", null); return
    }
    Thread {
      try {
        val (url, headers, payload) = when (provider) {
          "gemini" -> Triple(
            URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"),
            emptyMap<String, String>(),
            JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "hi")))))
          )
          "claude" -> Triple(
            URL("https://api.anthropic.com/v1/messages"),
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
            JSONObject().put("model", model).put("max_tokens", 16).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "hi")))
          )
          else -> {
            val ep = when (provider) {
              "groq" -> "https://api.groq.com/openai/v1/chat/completions"
              "nvidia" -> "https://integrate.api.nvidia.com/v1/chat/completions"
              "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
              else -> "https://api.openai.com/v1/chat/completions"
            }
            Triple(URL(ep), mapOf("Authorization" to "Bearer $key"),
              JSONObject().put("model", model).put("max_tokens", 16).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "hi"))))
          }
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
          requestMethod = "POST"; setRequestProperty("Content-Type", "application/json")
          headers.forEach { (k, v) -> setRequestProperty(k, v) }
          connectTimeout = 7000; readTimeout = 10000; doOutput = true
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
        val ok = conn.responseCode in 200..299
        val stream = if (ok) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        conn.disconnect()
        val msg = if (ok) "OK" else (try { JSONObject(text).optJSONObject("error")?.optString("message") } catch (_: Exception) { null } ?: "HTTP ${conn.responseCode}")
        mainHandler.post { webView.evaluateJavascript("window.onKeyTestResult($ok, ${JSONObject.quote(msg.take(70))})", null) }
      } catch (e: Exception) {
        mainHandler.post { webView.evaluateJavascript("window.onKeyTestResult(false, ${JSONObject.quote(e.localizedMessage ?: "Network error")})", null) }
      }
    }.start()
  }

  inner class ConnectBridge {
    @JavascriptInterface fun getActiveProvider(): String = prefs.getString("active_provider", "gemini") ?: "gemini"
    @JavascriptInterface fun getProviderState(id: String): String {
      val k = prefs.getString("key_$id", null) ?: (if (id == "gemini") prefs.getString("gemini_key", "") else "")
      val m = prefs.getString("model_$id", "")
      return JSONObject().put("key", k ?: "").put("model", m ?: "").toString()
    }
    @JavascriptInterface fun openKeyPortal(id: String) {
      val url = when (id) {
        "openai" -> "https://platform.openai.com/api-keys"
        "claude" -> "https://console.anthropic.com/settings/keys"
        "nvidia" -> "https://build.nvidia.com/settings/api-keys"
        "openrouter" -> "https://openrouter.ai/settings/keys"
        "groq" -> "https://console.groq.com/keys"
        else -> "https://aistudio.google.com/apikey"
      }
      mainHandler.post { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    @JavascriptInterface fun testApiKey(provider: String, model: String, key: String) = mainHandler.post { runKeyTest(provider, model.trim(), key.trim()) }
    @JavascriptInterface fun saveManual(provider: String, model: String, key: String) {
      mainHandler.post {
        if (key.isBlank() || model.isBlank()) { Toast.makeText(this@ConnectActivity, "Enter both Model ID and API Key", Toast.LENGTH_SHORT).show(); return@post }
        prefs.edit().putString("active_provider", provider).putString("active_model", model.trim())
          .putString("model_$provider", model.trim()).putString("key_$provider", key.trim()).putString("gemini_key", key.trim()).apply()
        Toast.makeText(this@ConnectActivity, "Connected to $provider!", Toast.LENGTH_SHORT).show(); finish()
      }
    }
  }
}
  
