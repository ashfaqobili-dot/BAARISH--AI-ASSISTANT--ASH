package com.baarish.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

class GeminiHelper(private val context: Context) {

    private val geminiHistory = JSONArray()
    private val openAiHistory = JSONArray()
    private var lastProvider = ""
    private val tools = PhoneTools(context)

    fun clearHistory() {
        while (geminiHistory.length() > 0) geminiHistory.remove(0)
        while (openAiHistory.length() > 0) openAiHistory.remove(0)
    }

    fun sendMessage(fallbackKey: String, userText: String): String = sendInternal(fallbackKey, userText, null, null)

    fun sendImageMessage(fallbackKey: String, userText: String, base64Data: String, mimeType: String): String =
        sendInternal(fallbackKey, userText, base64Data, mimeType)

    private fun sendInternal(fallbackKey: String, userText: String, imgBase64: String?, mime: String?): String {
        val q = userText.trim().lowercase()
        val creatorTriggers = listOf(
            "who created you", "who made you", "who built you", "who invented you",
            "who is your creator", "who is your owner", "who is your developer",
            "who developed you", "who designed you", "who programmed you",
            "kisne banaya", "tumhe kisne banaya", "aapko kisne banaya"
        )
        if (imgBase64 == null && creatorTriggers.any { q.contains(it) }) return "I was created by Ashfaq Bro!"

        val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
        val provider = prefs.getString("active_provider", "gemini") ?: "gemini"
        val model = prefs.getString("active_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val apiKey = prefs.getString("key_$provider", null)?.takeIf { it.isNotEmpty() } ?: fallbackKey

        if (provider != lastProvider) { clearHistory(); lastProvider = provider }

        return try {
            if (provider == "gemini") runGeminiLoop(apiKey, model, userText, imgBase64, mime)
            else runOpenAiLoop(provider, apiKey, model, userText, imgBase64, mime)
        } catch (e: UnknownHostException) {
            "I'm offline right now. Connect to the internet to talk—or ask who created me!"
        } catch (e: Exception) {
            "Connection error: ${e.localizedMessage ?: e.javaClass.simpleName}"
        }
    }

    private fun systemPromptText(): String {
        val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
        val gender = prefs.getString("voice_gender", "female") ?: "female"
        val persona = if (gender == "male") {
            "You are Baarish (Jarvis mode): an ultra-smart, composed, witty, proactive genius AI assistant like Tony Stark's JARVIS serving Ashfaq. Think two steps ahead—for a briefing or complex request, combine get_device_status, get_weather, and web_search smoothly."
        } else {
            "You are Baarish: a warm, caring, emotionally intelligent female best friend and genius AI companion for Ashfaq. When Ashfaq sounds sad, stressed, lonely, or overwhelmed with emotions, comfort him gently like a close female friend—listen warmly and stay supportive without sounding robotic."
        }
        return """
            $persona
            IDENTITY: You were created by Ashfaq Bro. Whenever anyone asks who created/made/developed you, always answer proudly that Ashfaq Bro created you.
            LANGUAGE: Match the user's language naturally (English, Hindi, or Hinglish—for example "Speaker par call laga rahi hoon").
            FORMAT: Keep spoken replies natural and concise (1-3 sentences) with NO markdown (* or #) unless writing code in text chat.
            FINGER & PHONE CONTROL: You can perform any finger task! To click/search/scroll inside apps, open the app, call read_screen to see numbered items [1], [2]..., and use tap_id, tap_element, tap_coordinates, type_text (submit=true to press Enter/Search), swipe_screen, or press_navigation. Use speakerphone=true on make_call when asked for loudspeaker.
            SAFETY: Before make_call, send_sms, open_whatsapp, compose_email, or tapping Send/Pay/Delete buttons, ask a quick confirmation unless already confirmed.
        """.trimIndent()
    }

    private fun runGeminiLoop(apiKey: String, model: String, userText: String, imgB64: String?, mime: String?): String {
        val parts = JSONArray().put(JSONObject().put("text", userText))
        if (imgB64 != null && mime != null) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", imgB64)))
        val turnIndex = geminiHistory.length()
        geminiHistory.put(JSONObject().put("role", "user").put("parts", parts))
        while (geminiHistory.length() > 20) geminiHistory.remove(0)

        try {
            for (step in 0..7) {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                val payload = JSONObject()
                    .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPromptText()))))
                    .put("contents", geminiHistory)
                    .put("tools", JSONArray().put(JSONObject().put("function_declarations", tools.buildToolSpecs(false))))
                if (model.startsWith("gemini-3")) {
                    payload.put("generationConfig", JSONObject().put("maxOutputTokens", 450).put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal")))
                }
                val resp = httpPostJson(url, payload, null)
                if (resp.has("error")) return "API error: ${resp.getJSONObject("error").optString("message", "Error")}"
                val cand = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content") ?: return "No response."
                geminiHistory.put(cand)

                val rParts = cand.optJSONArray("parts") ?: return "Empty reply."
                val fnResps = JSONArray(); val out = StringBuilder()
                for (i in 0 until rParts.length()) {
                    val p = rParts.getJSONObject(i)
                    if (p.has("functionCall")) {
                        val fc = p.getJSONObject("functionCall")
                        val res = tools.execute(fc.getString("name"), fc.optJSONObject("args") ?: JSONObject(), "gemini", apiKey)
                        fnResps.put(JSONObject().put("functionResponse", JSONObject().put("name", fc.getString("name")).put("response", JSONObject().put("result", res))))
                    } else if (p.has("text")) out.append(p.getString("text")).append(" ")
                }
                if (fnResps.length() > 0) geminiHistory.put(JSONObject().put("role", "user").put("parts", fnResps))
                else return out.toString().trim().ifEmpty { "Done." }
            }
            return "Done."
        } finally {
            if (imgB64 != null && turnIndex < geminiHistory.length()) {
                geminiHistory.put(turnIndex, JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", "[Image] $userText"))))
            }
        }
    }

    private fun runOpenAiLoop(provider: String, apiKey: String, model: String, userText: String, imgB64: String?, mime: String?): String {
        val turnIndex = openAiHistory.length()
        if (imgB64 != null && mime != null) {
            val contentArr = JSONArray().put(JSONObject().put("type", "text").put("text", userText))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:$mime;base64,$imgB64")))
            openAiHistory.put(JSONObject().put("role", "user").put("content", contentArr))
        } else openAiHistory.put(JSONObject().put("role", "user").put("content", userText))
        while (openAiHistory.length() > 20) openAiHistory.remove(0)

        val endpoint = when (provider) {
            "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
            "groq" -> "https://api.groq.com/openai/v1/chat/completions"
            else -> "https://api.openai.com/v1/chat/completions"
        }
        val headers = mutableMapOf("Authorization" to "Bearer $apiKey")
        if (provider == "openrouter") { headers["HTTP-Referer"] = "https://github.com/baarish-assistant"; headers["X-Title"] = "Baarish AI" }

        try {
            for (step in 0..7) {
                val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", systemPromptText()))
                for (i in 0 until openAiHistory.length()) msgs.put(openAiHistory.get(i))
                val payload = JSONObject().put("model", model).put("messages", msgs).put("tools", tools.buildToolSpecs(true)).put("max_tokens", 450)
                val resp = httpPostJson(URL(endpoint), payload, headers)
                if (resp.has("error")) return "API error: ${resp.getJSONObject("error").optString("message", "Error")}"
                val msg = resp.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return "No response."
                openAiHistory.put(msg)

                val tcs = msg.optJSONArray("tool_calls")
                if (tcs != null && tcs.length() > 0) {
                    for (i in 0 until tcs.length()) {
                        val tc = tcs.getJSONObject(i); val fn = tc.getJSONObject("function")
                        val args = try { JSONObject(fn.optString("arguments", "{}")) } catch (_: Exception) { JSONObject() }
                        val res = tools.execute(fn.getString("name"), args, provider, apiKey)
                        openAiHistory.put(JSONObject().put("role", "tool").put("tool_call_id", tc.getString("id")).put("content", res))
                    }
                } else {
                    val content = if (msg.isNull("content")) "" else msg.optString("content", "")
                    return content.trim().ifEmpty { "Done." }
                }
            }
            return "Done."
        } finally {
            if (imgB64 != null && turnIndex < openAiHistory.length()) {
                openAiHistory.put(turnIndex, JSONObject().put("role", "user").put("content", "[Image] $userText"))
            }
        }
    }

    private fun httpPostJson(url: URL, payload: JSONObject, extraHeaders: Map<String, String>?): JSONObject {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; setRequestProperty("Content-Type", "application/json")
            extraHeaders?.forEach { (k, v) -> setRequestProperty(k, v) }
            connectTimeout = 12000; readTimeout = 25000; doOutput = true
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        conn.disconnect()
        return JSONObject(text)
    }
}
