package com.baarish.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

class ConnectActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var webView: WebView
    private var activeServer: ServerSocket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#030612"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            addJavascriptInterface(ConnectBridge(), "ConnectBridge")
            loadUrl("file:///android_asset/connect.html")
        }
        setContentView(webView)
    }

    private fun startOpenRouterOAuth() {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.UTF_8)), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        Thread {
            try {
                activeServer?.close()
                val srv = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 120000 }
                activeServer = srv
                val cb = "http://127.0.0.1:${srv.localPort}/callback"
                val authUrl = "https://openrouter.ai/auth?callback_url=${Uri.encode(cb)}&code_challenge=$challenge&code_challenge_method=S256"
                mainHandler.post { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl))) }

                var code: String? = null
                while (code == null) {
                    val sock = srv.accept()
                    val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine() ?: ""
                    if (line.contains("code=")) {
                        code = line.substringAfter("?").substringBefore(" ").split("&").firstOrNull { it.startsWith("code=") }?.substringAfter("code=")
                        val html = "<html><body style='background:#030612;color:#fff;font-family:sans-serif;text-align:center;padding:40px;'><h2>Connected to Baarish!</h2><p>Return to the Baarish app.</p></body></html>"
                        sock.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nConnection: close\r\n\r\n$html".toByteArray())
                    } else sock.getOutputStream().write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n".toByteArray())
                    sock.close()
                }
                srv.close()

                val conn = (URL("https://openrouter.ai/api/v1/auth/keys").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); doOutput = true
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(JSONObject().put("code", code).put("code_verifier", verifier).put("code_challenge_method", "S256").toString()) }
                val key = JSONObject(BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }).optString("key", "")
                conn.disconnect()

                mainHandler.post {
                    if (key.isNotEmpty()) {
                        prefs.edit().putString("active_provider", "openrouter").putString("active_model", "openrouter/free")
                            .putString("model_openrouter", "openrouter/free").putString("key_openrouter", key).putString("gemini_key", key).apply()
                        Toast.makeText(this, "Signed in with OpenRouter!", Toast.LENGTH_LONG).show()
                        finish()
                    } else {
                        webView.evaluateJavascript("window.onOAuthDone('Failed', false)", null)
                        Toast.makeText(this, "Sign-in failed. Try manual key.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    webView.evaluateJavascript("window.onOAuthDone('Canceled', false)", null)
                    Toast.makeText(this, "Sign-in timed out or canceled.", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    override fun onDestroy() { try { activeServer?.close() } catch (_: Exception) {}; super.onDestroy() }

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
                "openrouter" -> "https://openrouter.ai/settings/keys"
                "groq" -> "https://console.groq.com/keys"
                else -> "https://aistudio.google.com/apikey"
            }
            mainHandler.post { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }

        @JavascriptInterface fun saveManual(provider: String, model: String, key: String) {
            mainHandler.post {
                if (key.isBlank() || model.isBlank()) {
                    Toast.makeText(this@ConnectActivity, "Enter both Model ID and API Key", Toast.LENGTH_SHORT).show()
                    return@post
                }
                prefs.edit().putString("active_provider", provider).putString("active_model", model.trim())
                    .putString("model_$provider", model.trim()).putString("key_$provider", key.trim()).putString("gemini_key", key.trim()).apply()
                Toast.makeText(this@ConnectActivity, "Connected to $provider!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        @JavascriptInterface fun startOAuth() = mainHandler.post { startOpenRouterOAuth() }
    }
}
