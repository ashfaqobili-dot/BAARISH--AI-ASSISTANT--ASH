package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhoneTools(private val context: Context) {

    private val mh = Handler(Looper.getMainLooper())
    private val memPrefs by lazy { context.getSharedPreferences("baarish_memory", Context.MODE_PRIVATE) }

    private fun safeStart(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mh.post {
            val launcher = BaarishAccessibilityService.instance ?: context
            try { launcher.startActivity(intent) } catch (_: Exception) {
                try { context.startActivity(intent) } catch (_: Exception) {}
            }
        }
    }

    fun getAllMemories(): String {
        val all = memPrefs.all
        if (all.isEmpty()) return ""
        return all.entries.joinToString("; ") { "${it.key}: ${it.value}" }
    }

    fun buildToolSpecs(openAi: Boolean): JSONArray {
        fun t(name: String, desc: String, props: List<Pair<String, String>>, req: List<String>, types: Map<String, String> = emptyMap()): JSONObject {
            val po = JSONObject()
            props.forEach { (k, d) ->
                val rt = types[k] ?: "string"
                po.put(k, JSONObject().put("type", if (openAi) rt.lowercase() else rt.uppercase()).put("description", d))
            }
            val fn = JSONObject().put("name", name).put("description", desc).put("parameters", JSONObject()
                .put("type", if (openAi) "object" else "OBJECT").put("properties", po).put("required", JSONArray(req)))
            return if (openAi) JSONObject().put("type", "function").put("function", fn) else fn
        }
        return JSONArray().apply {
            put(t("save_memory", "Remember a personal fact about the user permanently (birthday, friends, preferences, habits).", listOf("key" to "Short label e.g. best_friend", "value" to "Fact to remember"), listOf("key", "value")))
            put(t("dial_number", "Open phone dialing pad with a number typed, or call raw digits.", listOf("phone_number" to "Digits", "call_now" to "false to type in pad, true to call"), listOf("phone_number"), mapOf("call_now" to "boolean")))
            put(t("web_search", "Search live web ONLY when user asks for live news, cricket, facts, or Google search.", listOf("query" to "Search query"), listOf("query")))
            put(t("get_weather", "Get live current weather for any city.", listOf("city" to "City name"), listOf("city")))
            put(t("get_device_status", "Get current time, date, day, and battery percentage.", emptyList(), emptyList()))
            put(t("set_alarm", "Set an alarm.", listOf("hour" to "Hour 0-23", "minute" to "Minute 0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set a timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Turn torch on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "Control music: play, pause, next, previous.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open any installed app on phone like WhatsApp, YouTube, Gmail, Chrome, Instagram, Spotify.", listOf("app_name" to "App name"), listOf("app_name")))
            put(t("open_youtube", "Open YouTube and search for a video or song.", listOf("query" to "Search query"), listOf("query")))
            put(t("compose_email", "Open email app to compose an email.", listOf("to_email" to "Recipient", "subject" to "Subject", "body" to "Body"), listOf("to_email", "subject", "body")))
            put(t("read_screen", "Read numbered buttons, icons, switches, inputs on screen.", emptyList(), emptyList()))
            put(t("tap_id", "Click item by [number] from read_screen.", listOf("id" to "Number ID"), listOf("id"), mapOf("id" to "integer")))
            put(t("tap_element", "Tap button or item matching text.", listOf("text" to "Visible text"), listOf("text")))
            put(t("tap_coordinates", "Tap/long_press/double_tap at screen % (1-99).", listOf("x_percent" to "X 1-99", "y_percent" to "Y 1-99", "long_press" to "Hold", "double_tap" to "Double tap"), listOf("x_percent", "y_percent"), mapOf("x_percent" to "number", "y_percent" to "number", "long_press" to "boolean", "double_tap" to "boolean")))
            put(t("swipe_screen", "Finger swipe: up, down, left, right.", listOf("direction" to "Direction"), listOf("direction")))
            put(t("type_text", "Type text into input box on screen.", listOf("text" to "Text", "field_hint" to "Hint", "submit" to "Press Enter"), listOf("text"), mapOf("submit" to "boolean")))
            put(t("scroll_screen", "Scroll screen up or down.", listOf("direction" to "up or down"), listOf("direction")))
            put(t("press_navigation", "back, home, recents, notifications, quick_settings, screenshot.", listOf("action" to "Action"), listOf("action")))
            put(t("make_call", "Call contact. Set speakerphone=true for loudspeaker.", listOf("contact_name" to "Name or digits", "speakerphone" to "Loudspeaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS to contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("open_whatsapp", "Send WhatsApp message to a contact (opens chat & auto-taps Send if Accessibility is ON).", listOf("contact_name" to "Name", "message" to "Text", "auto_send" to "true to tap Send automatically"), listOf("contact_name", "message"), mapOf("auto_send" to "boolean")))
        }
    }

    fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
        val acc = BaarishAccessibilityService.instance
        return when (name) {
            "save_memory" -> {
                val k = args.optString("key").trim(); val v = args.optString("value").trim()
                if (k.isNotEmpty() && v.isNotEmpty()) { memPrefs.edit().putString(k, v).apply(); "Saved memory: $k = $v." } else "Nothing saved."
            }
            "dial_number" -> {
                val digits = args.optString("phone_number").replace(Regex("[^0-9+*#]"), "")
                if (digits.isEmpty()) return "No valid phone number found."
                val callNow = args.optBoolean("call_now", false)
                if (callNow && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits"))); "Calling $digits now."
                } else {
                    safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))); "Opened dialing pad with $digits."
                }
            }
            "web_search" -> runWebSearch(args.optString("query"), provider, apiKey)
            "get_weather" -> fetchWeather(args.optString("city"))
            "get_device_status" -> {
                val now = SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                "Current time: $now. Battery: ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (bm.isCharging) " (charging)" else ""}."
            }
            "set_alarm" -> {
                val h = args.optInt("hour", 7).coerceIn(0, 23); val m = args.optInt("minute", 0).coerceIn(0, 59)
                safeStart(Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, h); putExtra(AlarmClock.EXTRA_MINUTES, m); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish Alarm")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
                String.format(Locale.US, "Alarm set for %02d:%02d.", h, m)
            }
            "set_timer" -> {
                val sec = args.optInt("seconds", 60).coerceAtLeast(1)
                safeStart(Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, sec); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish Timer")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
                "Timer set for $sec seconds."
            }
            "toggle_flashlight" -> {
                val on = args.optBoolean("turn_on", true)
                try {
                    val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return "No flashlight found."
                    cm.setTorchMode(id, on); if (on) "Flashlight on." else "Flashlight off."
                } catch (_: Exception) { "Could not toggle flashlight." }
            }
            "media_control" -> {
                val code = when (args.optString("action").lowercase()) {
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                }
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); "Done."
            }
            "open_app" -> launchApp(args.optString("app_name"))
            "open_youtube" -> {
                val q = args.optString("query")
                val yt = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")).apply { setPackage("com.google.android.youtube") }
                if (context.packageManager.resolveActivity(yt, 0) != null) safeStart(yt)
                else safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
                try { Thread.sleep(1000) } catch (_: Exception) {}; "Opened YouTube search for '$q'."
            }
            "compose_email" -> {
                safeStart(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(args.optString("to_email"))}?subject=${Uri.encode(args.optString("subject"))}&body=${Uri.encode(args.optString("body"))}")))
                "Opened email compose window."
            }
            "read_screen" -> acc?.readScreenSummary() ?: "Screen Control (Accessibility) is OFF. Enable it in Settings."
            "tap_id" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF."
                val id = args.optInt("id", -1)
                if (acc.tapById(id)) { try { Thread.sleep(750) } catch (_: Exception) {}; "Tapped item #$id." } else "Item #$id not found."
            }
            "tap_element" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF."
                if (acc.tapByText(args.optString("text"))) { try { Thread.sleep(800) } catch (_: Exception) {}; "Tapped '${args.optString("text")}'." } else "Could not find '${args.optString("text")}'."
            }
            "tap_coordinates" -> {
                if (acc == null) return "Screen Control (Accessibility) is OFF."
                if (acc.tapPercent(args.optDouble("x_percent", 50.0).toFloat(), args.optDouble("y_percent", 50.0).toFloat(), args.optBoolean("long_press", false), args.optBoolean("double_tap", false))) {
                    try { Thread.sleep(700) } catch (_: Exception) {}; "Done."
                } else "Touch failed."
            }
            "swipe_screen" -> if (acc?.swipeGesture(args.optString("direction", "up")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Swiped." } else "Swipe failed."
            "type_text" -> if (acc?.typeText(args.optString("text"), args.optString("field_hint", ""), args.optBoolean("submit", false)) == true) "Typed text." else "No input field found."
            "scroll_screen" -> if (acc?.scrollScreen(args.optString("direction", "down")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Scrolled." } else "Could not scroll."
            "press_navigation" -> { if (acc == null) return "Screen Control is OFF."; acc.pressNav(args.optString("action", "back")); "Done." }
            "make_call", "send_sms", "open_whatsapp" -> contactTool(name, args)
            else -> "Unknown tool."
        }
    }

    fun tryDirectFallback(rawText: String): String? {
        val q = rawText.trim().lowercase().replace(" my ", " ").replace(" the ", " ")
        val rawDigits = rawText.replace(Regex("[^0-9]"), "")
        if ((q.contains("dial") || q.contains("pad") || q.contains("type")) && rawDigits.length >= 6) {
            return execute("dial_number", JSONObject().put("phone_number", rawDigits).put("call_now", false), "", "")
        }
        if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if ((q.contains("time") || q.contains("battery") || q.contains("date")) && q.length < 45) return execute("get_device_status", JSONObject(), "", "")
        if (q.contains("weather") && q.contains(" in ")) {
            val city = q.substringAfter(" in ").trim(' ', '?', '.', '!').split(" ").take(2).joinToString(" ")
            if (city.isNotEmpty()) return fetchWeather(city)
        }
        if (q.contains("youtube")) {
            val s = q.substringAfter("search ", "").ifEmpty { q.substringAfter("play ", "") }.replace("on youtube", "").trim()
            return if (s.isNotEmpty() && !s.contains("youtube")) execute("open_youtube", JSONObject().put("query", s), "", "") else launchApp("youtube")
        }
        if (q.startsWith("call ") || q.contains(" ko call")) {
            val spk = q.contains("speaker") || q.contains("loudspeaker")
            val name = q.replace("loudspeaker mein", "").replace("on speakerphone", "").replace("on speaker", "")
                .replace("loudspeaker", "").replace("speaker", "").replace("ko call karo", "").replace("ko call", "")
                .removePrefix("call ").replace("please", "").trim()
            if (name.isNotEmpty()) return contactTool("make_call", JSONObject().put("contact_name", name).put("speakerphone", spk))
        }
        if (q.contains("next song") || q.contains("next track")) return execute("media_control", JSONObject().put("action", "next"), "", "")
        if (q.contains("pause music") || q.contains("pause song")) return execute("media_control", JSONObject().put("action", "pause"), "", "")
        if (q.startsWith("open ") || q.startsWith("launch ")) {
            val app = q.removePrefix("open ").removePrefix("launch ").removeSuffix(" app").trim()
            return launchApp(app)
        }
        return null
    }

    private fun quickFreeLookup(query: String): String? {
        try {
            val abs = JSONObject(httpGet("https://api.duckduckgo.com/?q=${Uri.encode(query)}&format=json&no_html=1&skip_disambig=1")).optString("AbstractText", "")
            if (abs.isNotEmpty()) return abs
            val ext = JSONObject(httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/${Uri.encode(query.trim().replace(" ", "_"))}")).optString("extract", "")
            if (ext.isNotEmpty()) return ext
        } catch (_: Exception) {}
        return null
    }

    private fun runWebSearch(query: String, provider: String, apiKey: String): String {
        if (provider == "gemini" && apiKey.isNotEmpty()) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", "Search and summarize concisely: $query")))))
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                val c = (url.openConnection() as HttpURLConnection).apply { requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); connectTimeout = 8000; readTimeout = 15000; doOutput = true }
                OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                if (c.responseCode in 200..299) {
                    val txt = BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }; c.disconnect()
                    val ans = JSONObject(txt).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text", "") ?: ""
                    if (ans.isNotEmpty()) return ans
                } else c.disconnect()
            } catch (_: Exception) {}
        }
        return quickFreeLookup(query) ?: "No instant result found for '$query'."
    }

    @Suppress("DEPRECATION") private fun setLegacySpeaker(am: AudioManager) { am.isSpeakerphoneOn = true }
    @Suppress("DEPRECATION") private fun getLegacySms(): SmsManager = SmsManager.getDefault()

    private fun enableSpeakerAfterDial() {
        Thread {
            try {
                Thread.sleep(1900)
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
                else setLegacySpeaker(am)
            } catch (_: Exception) {}
        }.start()
    }

    private fun fetchWeather(city: String): String {
        return try {
            val geo = JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1"))
            val loc = geo.optJSONArray("results")?.optJSONObject(0) ?: return "City '$city' not found."
            val cur = JSONObject(httpGet("https://api.open-meteo.com/v1/forecast?latitude=${loc.getDouble("latitude")}&longitude=${loc.getDouble("longitude")}&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m")).getJSONObject("current")
            val desc = when (cur.optInt("weather_code", 0)) { 0 -> "Clear sky"; in 1..3 -> "Partly cloudy"; 45, 48 -> "Foggy"; in 51..67 -> "Rain"; in 71..77 -> "Snow"; in 80..82 -> "Showers"; in 95..99 -> "Storm"; else -> "Cloudy" }
            "Weather in ${loc.optString("name", city)}: ${cur.optDouble("temperature_2m")}°C, $desc, humidity ${cur.optInt("relative_humidity_2m")}%, wind ${cur.optDouble("wind_speed_10m")} km/h."
        } catch (_: Exception) { "Could not fetch weather right now." }
    }

    private fun httpGet(urlStr: String): String {
        val c = (URL(urlStr).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 10000; setRequestProperty("User-Agent", "BaarishAI/1.0") }
        return BufferedReader(InputStreamReader(c.inputStream)).use { it.rea
