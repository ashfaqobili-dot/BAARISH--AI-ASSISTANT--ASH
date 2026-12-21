package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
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

    fun clearHistory() {
        while (geminiHistory.length() > 0) geminiHistory.remove(0)
        while (openAiHistory.length() > 0) openAiHistory.remove(0)
    }

    fun sendMessage(fallbackKey: String, userText: String): String {
        val q = userText.trim().lowercase()
        val creatorTriggers = listOf(
            "who created you", "who made you", "who built you", "who invented you",
            "who is your creator", "who is your owner", "who is your developer",
            "who developed you", "who designed you", "who programmed you",
            "kisne banaya", "tumhe kisne banaya", "aapko kisne banaya"
        )
        if (creatorTriggers.any { q.contains(it) }) {
            return "I was created by Ashfaq Bro!"
        }

        val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
        val provider = prefs.getString("active_provider", "gemini") ?: "gemini"
        val model = prefs.getString("active_model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        val apiKey = prefs.getString("key_$provider", null)?.takeIf { it.isNotEmpty() } ?: fallbackKey

        if (provider != lastProvider) {
            clearHistory()
            lastProvider = provider
        }

        return try {
            if (provider == "gemini") runGeminiLoop(apiKey, model, userText)
            else runOpenAiLoop(provider, apiKey, model, userText)
        } catch (e: UnknownHostException) {
            "I am currently offline. Connect to the internet to chat, or ask me who created me!"
        } catch (e: Exception) {
            "Connection error: ${e.localizedMessage ?: e.javaClass.simpleName}"
        }
    }

    private fun systemPromptText(): String = """
        Your name is Baarish. You are a smart, hands-free AI phone agent on an Android phone in India.
        IMPORTANT IDENTITY RULE: You were created by Ashfaq Bro. Whenever anyone asks who created you, who made you, or who your developer/owner is, always proudly answer that you were created by Ashfaq Bro.
        Keep spoken replies concise (1-3 sentences) with NO markdown symbols (* or #) unless writing code in chat.
        You have tools to: open_app, open_youtube, compose_email, read_screen, tap_element, type_text, scroll_screen, press_navigation, make_call, send_sms, and open_whatsapp.
        When asked to open YouTube, Gmail/emails, or any app, launch it and if asked to find/click something inside it, call read_screen next and act step-by-step.
        SAFETY: Before calling make_call, send_sms, open_whatsapp, compose_email, or tapping Send/Pay/Delete buttons, ask a quick 1-sentence confirmation unless already confirmed.
    """.trimIndent()

    private fun runGeminiLoop(apiKey: String, model: String, userText: String): String {
        geminiHistory.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userText))))
        while (geminiHistory.length() > 20) geminiHistory.remove(0)

        for (step in 0..6) {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            val payload = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPromptText()))))
                .put("contents", geminiHistory)
                .put("tools", JSONArray().put(JSONObject().put("function_declarations", buildToolSpecs(false))))
            if (model.startsWith("gemini-3")) {
                payload.put("generationConfig", JSONObject().put("maxOutputTokens", 400).put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal")))
            }

            val resp = httpPostJson(url, payload, null)
            if (resp.has("error")) return "API error: ${resp.getJSONObject("error").optString("message", "Error")}"
            val cand = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content") ?: return "No response."
            geminiHistory.put(cand)

            val parts = cand.optJSONArray("parts") ?: return "Empty reply."
            val fnResponses = JSONArray()
            val textOut = StringBuilder()

            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("functionCall")) {
                    val fc = p.getJSONObject("functionCall")
                    val res = executeTool(fc.getString("name"), fc.optJSONObject("args") ?: JSONObject())
                    fnResponses.put(JSONObject().put("functionResponse", JSONObject().put("name", fc.getString("name")).put("response", JSONObject().put("result", res))))
                } else if (p.has("text")) textOut.append(p.getString("text")).append(" ")
            }

            if (fnResponses.length() > 0) geminiHistory.put(JSONObject().put("role", "user").put("parts", fnResponses))
            else return textOut.toString().trim().ifEmpty { "Done." }
        }
        return "Done."
    }

    private fun runOpenAiLoop(provider: String, apiKey: String, model: String, userText: String): String {
        openAiHistory.put(JSONObject().put("role", "user").put("content", userText))
        while (openAiHistory.length() > 20) openAiHistory.remove(0)

        val endpoint = when (provider) {
            "openrouter" -> "https://openrouter.ai/api/v1/chat/completions"
            "groq" -> "https://api.groq.com/openai/v1/chat/completions"
            else -> "https://api.openai.com/v1/chat/completions"
        }

        val headers = mutableMapOf("Authorization" to "Bearer $apiKey")
        if (provider == "openrouter") {
            headers["HTTP-Referer"] = "https://github.com/baarish-assistant"
            headers["X-Title"] = "Baarish AI"
        }

        for (step in 0..6) {
            val messages = JSONArray().put(JSONObject().put("role", "system").put("content", systemPromptText()))
            for (i in 0 until openAiHistory.length()) messages.put(openAiHistory.get(i))

            val payload = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("tools", buildToolSpecs(true))
                .put("max_tokens", 400)

            val resp = httpPostJson(URL(endpoint), payload, headers)
            if (resp.has("error")) return "API error: ${resp.getJSONObject("error").optString("message", "Error")}"
            val msg = resp.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return "No response."
            openAiHistory.put(msg)

            val toolCalls = msg.optJSONArray("tool_calls")
            if (toolCalls != null && toolCalls.length() > 0) {
                for (i in 0 until toolCalls.length()) {
                    val tc = toolCalls.getJSONObject(i)
                    val fn = tc.getJSONObject("function")
                    val args = try { JSONObject(fn.optString("arguments", "{}")) } catch (_: Exception) { JSONObject() }
                    val res = executeTool(fn.getString("name"), args)
                    openAiHistory.put(JSONObject().put("role", "tool").put("tool_call_id", tc.getString("id")).put("content", res))
                }
            } else {
                val content = if (msg.isNull("content")) "" else msg.optString("content", "")
                return content.trim().ifEmpty { "Done." }
            }
        }
        return "Done."
    }

    private fun httpPostJson(url: URL, payload: JSONObject, extraHeaders: Map<String, String>?): JSONObject {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            extraHeaders?.forEach { (k, v) -> setRequestProperty(k, v) }
            connectTimeout = 12000; readTimeout = 25000; doOutput = true
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        conn.disconnect()
        return JSONObject(text)
    }

    private fun buildToolSpecs(openAiFormat: Boolean): JSONArray {
        fun tool(name: String, desc: String, props: List<Pair<String, String>>, req: List<String>): JSONObject {
            val pObj = JSONObject()
            props.forEach { (k, d) -> pObj.put(k, JSONObject().put("type", if (openAiFormat) "string" else "STRING").put("description", d)) }
            val fn = JSONObject().put("name", name).put("description", desc).put("parameters", JSONObject()
                .put("type", if (openAiFormat) "object" else "OBJECT")
                .put("properties", pObj)
                .put("required", JSONArray(req)))
            return if (openAiFormat) JSONObject().put("type", "function").put("function", fn) else fn
        }
        return JSONArray().apply {
            put(tool("open_app", "Open any installed app on the phone like YouTube, Gmail, Chrome, Spotify, Settings.", listOf("app_name" to "App name"), listOf("app_name")))
            put(tool("open_youtube", "Open YouTube and search for a video or topic.", listOf("query" to "Search query"), listOf("query")))
            put(tool("compose_email", "Open email app to compose an email.", listOf("to_email" to "Recipient email", "subject" to "Subject", "body" to "Email body"), listOf("to_email", "subject", "body")))
            put(tool("read_screen", "Read visible text, buttons, and inputs on the current screen.", emptyList(), emptyList()))
            put(tool("tap_element", "Tap a button or item on screen matching the given text.", listOf("text" to "Visible button or item text"), listOf("text")))
            put(tool("type_text", "Type text into an input/search field on screen.", listOf("text" to "Text to type", "field_hint" to "Optional field hint"), listOf("text")))
            put(tool("scroll_screen", "Scroll the current screen up or down.", listOf("direction" to "up or down"), listOf("direction")))
            put(tool("press_navigation", "Press phone navigation button: back, home, or recents.", listOf("action" to "back, home, or recents"), listOf("action")))
            put(tool("make_call", "Call a saved contact by name.", listOf("contact_name" to "Contact name"), listOf("contact_name")))
            put(tool("send_sms", "Send an SMS to a saved contact.", listOf("contact_name" to "Contact name", "message" to "SMS text"), listOf("contact_name", "message")))
            put(tool("open_whatsapp", "Open WhatsApp chat to a contact with a pre-filled message.", listOf("contact_name" to "Contact name", "message" to "Message text"), listOf("contact_name", "message")))
        }
    }

    private fun executeTool(name: String, args: JSONObject): String {
        val acc = BaarishAccessibilityService.instance
        return when (name) {
            "open_app" -> launchAppByName(args.optString("app_name"))
            "open_youtube" -> {
                val q = args.optString("query")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")).apply {
                    setPackage("com.google.android.youtube"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try { context.startActivity(intent) } catch (_: Exception) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                }
                try { Thread.sleep(1000) } catch (_: Exception) {}
                "Opened YouTube search for '$q'."
            }
            "compose_email" -> {
                val to = args.optString("to_email"); val sub = args.optString("subject"); val body = args.optString("body")
                val uri = Uri.parse("mailto:${Uri.encode(to)}?subject=${Uri.encode(sub)}&body=${Uri.encode(body)}")
                context.startActivity(Intent(Intent.ACTION_SENDTO, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                "Opened email compose window to $to."
            }
            "read_screen" -> acc?.readScreenSummary() ?: "Screen Control (Accessibility) is OFF. Ask user to enable it in Baarish Settings."
            "tap_element" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF. Ask user to enable it in Baarish Settings."
                if (acc.tapByText(args.optString("text"))) { try { Thread.sleep(800) } catch (_: Exception) {}; "Tapped '${args.optString("text")}'." }
                else "Could not find '${args.optString("text")}' on screen."
            }
            "type_text" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF."
                if (acc.typeText(args.optString("text"), args.optString("field_hint", ""))) "Typed text." else "No input field found on screen."
            }
            "scroll_screen" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF."
                if (acc.scrollScreen(args.optString("direction", "down"))) { try { Thread.sleep(600) } catch (_: Exception) {}; "Scrolled." } else "Could not scroll."
            }
            "press_navigation" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF."
                acc.pressNav(args.optString("action", "back")); "Pressed ${args.optString("action", "back")}."
            }
            "make_call", "send_sms", "open_whatsapp" -> executeContactTool(name, args)
            else -> "Unknown tool."
        }
    }

    private fun launchAppByName(query: String): String {
        val q = when (query.trim().lowercase()) {
            "yt" -> "youtube"; "mail", "mails", "email" -> "gmail"; else -> query.trim().lowercase()
        }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
            ?: return "App '$query' not found on this phone."
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            ?: return "Cannot open ${match.loadLabel(pm)}."
        context.startActivity(launch)
        try { Thread.sleep(1000) } catch (_: Exception) {}
        return "Opened ${match.loadLabel(pm)}."
    }

    private fun executeContactTool(name: String, args: JSONObject): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission not granted."
        val matches = findContacts(args.optString("contact_name").trim())
        if (matches.isEmpty()) return "No contact found matching '${args.optString("contact_name")}'."
        if (matches.size > 1) return "Multiple contacts matched: ${matches.take(4).joinToString(", ") { it.first }}. Ask which one."
        val (matchedName, rawNumber) = matches.first(); val message = args.optString("message").trim()
        return when (name) {
            "make_call" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "Call permission not granted."
                context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$rawNumber")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                "Calling $matchedName now."
            }
            "send_sms" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return "SMS permission not granted."
                try {
                    val sm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java)
                    else @Suppress("DEPRECATION") SmsManager.getDefault()
                    if (message.length > 160) sm.sendMultipartTextMessage(rawNumber, null, sm.divideMessage(message), null, null)
                    else sm.sendTextMessage(rawNumber, null, message, null, null)
                    "SMS sent to $matchedName."
                } catch (_: Exception) { "Could not send SMS. Enable Allow restricted settings for Baarish." }
            }
            else -> {
                var digits = rawNumber.replace(Regex("[^0-9+]"), "").removePrefix("+")
                if (digits.length == 10) digits = "91$digits" else if (digits.startsWith("0") && digits.length == 11) digits = "91" + digits.substring(1)
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(message)}")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                "Opened WhatsApp for $matchedName."
            }
        }
    }

    private fun findContacts(query: String): List<Pair<String, String>> {
        val exact = mutableListOf<Pair<String, String>>(); val starts = mutableListOf<Pair<String, String>>(); val contains = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>(); val q = query.lowercase()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME); val numi = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val n = c.getString(ni) ?: continue; val num = c.getString(numi) ?: continue; val l = n.lowercase()
                if (seen.add(l)) when { l == q -> exact.add(n to num); l.startsWith(q) -> starts.add(n to num); l.contains(q) -> contains.add(n to num) }
            }
        }
        return when { exact.isNotEmpty() -> exact; starts.isNotEmpty() -> starts; else -> contains }
    }
}
