package com.baarish.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Base64
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
    private var selectedProvider = "gemini"

    private lateinit var tvProviderInfo: TextView
    private lateinit var etModel: EditText
    private lateinit var etKey: EditText
    private lateinit var presetRow: LinearLayout
    private lateinit var btnOAuth: Button
    private lateinit var btnGoogleLink: Button
    private lateinit var providerButtons: Map<String, Button>
    private var activeServer: ServerSocket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedProvider = prefs.getString("active_provider", "gemini") ?: "gemini"

        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#040714")) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        scroll.addView(root)

        val title = TextView(this).apply {
            text = "✨ Connect BAARISH AI"
            textSize = 24f; setTextColor(Color.parseColor("#F8FAFC")); setPadding(0, 0, 0, (4 * d).toInt())
        }
        val sub = TextView(this).apply {
            text = "Sign in with Google/GitHub via OpenRouter (free ChatGPT, Claude & Gemini), or connect Google AI / ChatGPT directly."
            textSize = 13f; setTextColor(Color.parseColor("#94A3B8")); setPadding(0, 0, 0, (16 * d).toInt())
        }
        root.addView(title); root.addView(sub)

        btnOAuth = Button(this).apply {
            text = "🌐 1-Tap Sign In (OpenRouter • Google / GitHub)"
            isAllCaps = false; textSize = 14f; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#0EA5E9"), Color.parseColor("#A855F7"))).apply { cornerRadius = 16f * d }
            setPadding((14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt(), (14 * d).toInt())
            setOnClickListener { startOpenRouterOAuth() }
        }
        root.addView(btnOAuth)

        btnGoogleLink = Button(this).apply {
            text = "🔷 Sign In to Google AI Studio (Free Gemini Key)"
            isAllCaps = false; textSize = 14f; setTextColor(Color.parseColor("#E2E8F0"))
            background = GradientDrawable().apply { cornerRadius = 16f * d; setColor(Color.parseColor("#111936")); setStroke(2, Color.parseColor("#38BDF8")) }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * d).toInt() }
            setPadding((14 * d).toInt(), (13 * d).toInt(), (14 * d).toInt(), (13 * d).toInt())
            setOnClickListener {
                Toast.makeText(this@ConnectActivity, "Sign in with Google -> Create API key -> Paste below", Toast.LENGTH_LONG).show()
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            }
        }
        root.addView(btnGoogleLink)

        val lbl = TextView(this).apply {
            text = "CHOOSE MODEL & PASTE KEY"
            textSize = 11f; setTextColor(Color.parseColor("#64748B")); setPadding(0, (20 * d).toInt(), 0, (8 * d).toInt())
        }
        root.addView(lbl)

        val provRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val map = mutableMapOf<String, Button>()
        listOf("gemini" to "Google AI", "openai" to "ChatGPT", "openrouter" to "OpenRouter", "groq" to "Groq").forEach { (id, label) ->
            val b = Button(this).apply {
                text = label; isAllCaps = false; textSize = 12f; setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (4 * d).toInt() }
                setOnClickListener { selectProvider(id) }
            }
            map[id] = b; provRow.addView(b)
        }
        providerButtons = map; root.addView(provRow)

        tvProviderInfo = TextView(this).apply { textSize = 12f; setTextColor(Color.parseColor("#22D3EE")); setPadding(0, (12 * d).toInt(), 0, (6 * d).toInt()) }
        root.addView(tvProviderInfo)

        etModel = EditText(this).apply {
            hint = "Model ID"; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#64748B"))
            background = GradientDrawable().apply { cornerRadius = 12f * d; setColor(Color.parseColor("#0F172A")); setStroke(1, Color.parseColor("#334155")) }
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
        }
        root.addView(etModel)

        presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (8 * d).toInt(), 0, (12 * d).toInt()) }
        root.addView(presetRow)

        etKey = EditText(this).apply {
            hint = "Paste API Key here"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#64748B"))
            background = GradientDrawable().apply { cornerRadius = 12f * d; setColor(Color.parseColor("#0F172A")); setStroke(1, Color.parseColor("#334155")) }
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
        }
        root.addView(etKey)

        val btnGetKey = Button(this).apply {
            text = "🔑 Open Key Page for Selected Provider"
            isAllCaps = false; setTextColor(Color.parseColor("#CBD5E1"))
            background = GradientDrawable().apply { cornerRadius = 12f * d; setColor(Color.parseColor("#1E293B")) }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * d).toInt() }
            setOnClickListener { openKeyPortal() }
        }
        root.addView(btnGetKey)

        val btnSave = Button(this).apply {
            text = "✅ Save & Launch Baarish"
            isAllCaps = false; textSize = 15f; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#0284C7"))).apply { cornerRadius = 14f * d }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (14 * d).toInt() }
            setOnClickListener { saveManualSettings() }
        }
        root.addView(btnSave)

        setContentView(scroll)
        selectProvider(selectedProvider)
    }

    private fun selectProvider(id: String) {
        selectedProvider = id
        val d = resources.displayMetrics.density
        providerButtons.forEach { (key, btn) ->
            btn.background = GradientDrawable().apply {
                cornerRadius = 10f * d
                setColor(Color.parseColor(if (key == id) "#2563EB" else "#111936"))
            }
        }
        val (info, defModel, presets) = when (id) {
            "openai" -> Triple("ChatGPT (OpenAI): Official GPT models", "gpt-4o-mini", listOf("gpt-4o-mini", "gpt-4.1-mini", "gpt-5-mini"))
            "openrouter" -> Triple("OpenRouter: Free models + ChatGPT + Claude + DeepSeek", "openrouter/free", listOf("openrouter/free", "openai/gpt-4o-mini", "anthropic/claude-sonnet-4"))
            "groq" -> Triple("Groq: Ultra-fast Free Llama models", "llama-3.3-70b-versatile", listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"))
            else -> Triple("Google AI (Gemini): Free Google AI Studio key", "gemini-3.5-flash-lite", listOf("gemini-3.5-flash-lite", "gemini-3.8-flash"))
        }
        tvProviderInfo.text = info
        etModel.setText(prefs.getString("model_$id", null) ?: defModel)
        val savedKey = prefs.getString("key_$id", null) ?: (if (id == "gemini") prefs.getString("gemini_key", "") else "")
        etKey.setText(savedKey ?: "")

        presetRow.removeAllViews()
        presets.forEach { m ->
            val chip = Button(this).apply {
                text = m.substringAfterLast("/"); isAllCaps = false; textSize = 11f; setTextColor(Color.parseColor("#E2E8F0"))
                background = GradientDrawable().apply { cornerRadius = 10f * d; setColor(Color.parseColor("#1E293B")) }
                layoutParams = LinearLayout.LayoutParams(0, (36 * d).toInt(), 1f).apply { marginEnd = (4 * d).toInt() }
                setOnClickListener { etModel.setText(m) }
            }
            presetRow.addView(chip)
        }
    }

    private fun openKeyPortal() {
        val url = when (selectedProvider) {
            "openai" -> "https://platform.openai.com/api-keys"
            "openrouter" -> "https://openrouter.ai/settings/keys"
            "groq" -> "https://console.groq.com/keys"
            else -> "https://aistudio.google.com/apikey"
        }
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun saveManualSettings() {
        val key = etKey.text.toString().trim(); val model = etModel.text.toString().trim()
        if (key.isEmpty() || model.isEmpty()) { Toast.makeText(this, "Enter both Model ID and API Key", Toast.LENGTH_SHORT).show(); return }
        prefs.edit().putString("active_provider", selectedProvider).putString("active_model", model)
            .putString("model_$selectedProvider", model).putString("key_$selectedProvider", key).putString("gemini_key", key).apply()
        Toast.makeText(this, "Connected to $selectedProvider!", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun startOpenRouterOAuth() {
        btnOAuth.isEnabled = false; btnOAuth.text = "Waiting for sign-in in Chrome..."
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
                        val html = "<html><body style='background:#040714;color:#fff;font-family:sans-serif;text-align:center;padding:40px;'><h2>Connected to Baarish!</h2><p>Return to the Baarish app.</p></body></html>"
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
                        Toast.makeText(this, "Signed in with OpenRouter!", Toast.LENGTH_LONG).show(); finish()
                    } else resetOAuth("Sign-in failed. Try manual key.")
                }
            } catch (_: Exception) { mainHandler.post { resetOAuth("Sign-in timed out or canceled.") } }
        }.start()
    }

    private fun resetOAuth(msg: String) {
        btnOAuth.isEnabled = true; btnOAuth.text = "🌐 1-Tap Sign In (OpenRouter • Google / GitHub)"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() { try { activeServer?.close() } catch (_: Exception) {}; super.onDestroy() }
}
