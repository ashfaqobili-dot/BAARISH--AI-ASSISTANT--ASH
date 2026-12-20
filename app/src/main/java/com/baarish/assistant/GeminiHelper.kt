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

class GeminiHelper(private val context: Context) {

    private val history = JSONArray()
    private val modelName = "gemini-3.8-flash"

    fun clearHistory() {
        while (history.length() > 0) {
            history.remove(0)
        }
    }

    fun sendMessage(apiKey: String, userText: String): String {
        val userPart = JSONObject().put("text", userText)
        val userTurn = JSONObject()
            .put("role", "user")
            .put("parts", JSONArray().put(userPart))
        history.put(userTurn)

        // Keep conversation history manageable
        while (history.length() > 24) {
            history.remove(0)
        }

        return try {
            runConversationLoop(apiKey)
        } catch (e: Exception) {
            "Sorry, I could not connect to Gemini. Check your internet or API key."
        }
    }

    private fun runConversationLoop(apiKey: String): String {
        for (step in 0..3) {
            val responseJson = callGeminiApi(apiKey)
            if (responseJson.has("error")) {
                val errMsg = responseJson.getJSONObject("error").optString("message", "API Error")
                return "Gemini error: $errMsg"
            }

            val candidates = responseJson.optJSONArray("candidates") ?: return "No response from Gemini."
            if (candidates.length() == 0) return "No response from Gemini."

            val candidateContent = candidates.getJSONObject(0).optJSONObject("content")
                ?: return "Empty response."

            // Preserve raw content (including any thoughtSignature) in history
            history.put(candidateContent)

            val parts = candidateContent.optJSONArray("parts") ?: return "Empty reply."
            val functionResponses = JSONArray()
            val textBuilder = StringBuilder()

            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.has("functionCall")) {
                    val fnCall = part.getJSONObject("functionCall")
                    val fnName = fnCall.getString("name")
                    val fnArgs = fnCall.optJSONObject("args") ?: JSONObject()
                    val result = executeTool(fnName, fnArgs)

                    val fnRespObj = JSONObject()
                        .put("name", fnName)
                        .put("response", JSONObject().put("result", result))
                    functionResponses.put(JSONObject().put("functionResponse", fnRespObj))
                } else if (part.has("text")) {
                    textBuilder.append(part.getString("text")).append(" ")
                }
            }

            if (functionResponses.length() > 0) {
                val toolTurn = JSONObject()
                    .put("role", "user")
                    .put("parts", functionResponses)
                history.put(toolTurn)
            } else {
                val finalText = textBuilder.toString().trim()
                return if (finalText.isNotEmpty()) finalText else "Done."
            }
        }
        return "Done."
    }

    private fun callGeminiApi(apiKey: String): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 15000
            readTimeout = 25000
            doOutput = true
        }

        val payload = JSONObject()
            .put("system_instruction", buildSystemInstruction())
            .put("contents", history)
            .put("tools", buildTools())

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload.toString())
        }

        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val responseStr = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        conn.disconnect()
        return JSONObject(responseStr)
    }

    private fun buildSystemInstruction(): JSONObject {
        val prompt = """
            Your name is Baarish. You are a warm, smart, completely hands-free personal AI assistant on an Android phone in India.
            Keep every answer short, clear, and conversational. Never use markdown symbols like *, #, or bullet points because your replies are spoken aloud.
            You have tools to make_call, send_sms, and open_whatsapp.
            IMPORTANT: Before calling make_call, send_sms, or open_whatsapp, ask a brief 1-sentence confirmation first (for example: "Should I call Mom?" or "Send 'On my way' to Rahul by SMS?"), UNLESS the user already clearly confirmed it.
            If multiple contacts match a name, list the matching names and ask which one they want.
        """.trimIndent()

        return JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
    }

    private fun buildTools(): JSONArray {
        val callFn = JSONObject()
            .put("name", "make_call")
            .put("description", "Places a phone call to a contact by name.")
            .put("parameters", JSONObject()
                .put("type", "OBJECT")
                .put("properties", JSONObject()
                    .put("contact_name", JSONObject().put("type", "STRING").put("description", "Name of the contact to call"))
                )
                .put("required", JSONArray().put("contact_name"))
            )

        val smsFn = JSONObject()
            .put("name", "send_sms")
            .put("description", "Sends an SMS text message to a contact by name.")
            .put("parameters", JSONObject()
                .put("type", "OBJECT")
                .put("properties", JSONObject()
                    .put("contact_name", JSONObject().put("type", "STRING").put("description", "Name of the contact"))
                    .put("message", JSONObject().put("type", "STRING").put("description", "The SMS text message to send"))
                )
                .put("required", JSONArray().put("contact_name").put("message"))
            )

        val waFn = JSONObject()
            .put("name", "open_whatsapp")
            .put("description", "Opens a WhatsApp chat to a contact with a pre-filled message.")
            .put("parameters", JSONObject()
                .put("type", "OBJECT")
                .put("properties", JSONObject()
                    .put("contact_name", JSONObject().put("type", "STRING").put("description", "Name of the contact"))
                    .put("message", JSONObject().put("type", "STRING").put("description", "The WhatsApp message text"))
                )
                .put("required", JSONArray().put("contact_name").put("message"))
            )

        val declarations = JSONArray().put(callFn).put(smsFn).put(waFn)
        return JSONArray().put(JSONObject().put("function_declarations", declarations))
    }

    private fun executeTool(name: String, args: JSONObject): String {
        val contactName = args.optString("contact_name", "").trim()
        val message = args.optString("message", "").trim()

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return "Contacts permission is not granted yet. Ask the user to grant permissions in the app."
        }

        val matches = findContacts(contactName)
        if (matches.isEmpty()) {
            return "No contact found matching '$contactName'."
        }
        if (matches.size > 1) {
            val names = matches.take(4).joinToString(", ") { it.first }
            return "Multiple contacts matched: $names. Ask the user which one they mean."
        }

        val (matchedName, rawNumber) = matches.first()

        return when (name) {
            "make_call" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                    return "Phone call permission is not granted."
                }
                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$rawNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                "Calling $matchedName now."
            }

            "send_sms" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                    return "SMS permission is not granted."
                }
                try {
                    val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.getSystemService(SmsManager::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        SmsManager.getDefault()
                    }
                    if (message.length > 160) {
                        val parts = smsManager.divideMessage(message)
                        smsManager.sendMultipartTextMessage(rawNumber, null, parts, null, null)
                    } else {
                        smsManager.sendTextMessage(rawNumber, null, message, null, null)
                    }
                    "SMS sent to $matchedName."
                } catch (e: Exception) {
                    "Could not send SMS. Ask the user to enable Allow restricted settings for Baarish in phone Settings, Apps."
                }
            }

            "open_whatsapp" -> {
                var digits = rawNumber.replace(Regex("[^0-9+]"), "")
                digits = digits.removePrefix("+")
                if (digits.length == 10) {
                    digits = "91$digits"
                } else if (digits.startsWith("0") && digits.length == 11) {
                    digits = "91" + digits.substring(1)
                }
                val url = "https://api.whatsapp.com/send?phone=$digits&text=${Uri.encode(message)}"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                "Opened WhatsApp for $matchedName with your message ready."
            }

            else -> "Unknown tool requested."
        }
    }

    private fun findContacts(query: String): List<Pair<String, String>> {
        val exact = mutableListOf<Pair<String, String>>()
        val starts = mutableListOf<Pair<String, String>>()
        val contains = mutableListOf<Pair<String, String>>()
        val seenNames = mutableSetOf<String>()
        val q = query.lowercase()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection, null, null, null
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIdx) ?: continue
                val num = cursor.getString(numIdx) ?: continue
                val lower = name.lowercase()
                if (!seenNames.contains(lower)) {
                    when {
                        lower == q -> {
                            seenNames.add(lower)
                            exact.add(name to num)
                        }
                        lower.startsWith(q) -> {
                            seenNames.add(lower)
                            starts.add(name to num)
                        }
                        lower.contains(q) -> {
                            seenNames.add(lower)
                            contains.add(name to num)
                        }
                    }
                }
            }
        }

        return when {
            exact.isNotEmpty() -> exact
            starts.isNotEmpty() -> starts
            else -> contains
        }
    }
}
