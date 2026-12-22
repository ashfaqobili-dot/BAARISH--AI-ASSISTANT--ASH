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

    private fun safeStart(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mh.post {
            val launcher = BaarishAccessibilityService.instance ?: context
            try { launcher.startActivity(intent) } catch (_: Exception) {
                try { context.startActivity(intent) } catch (_: Exception) {}
            }
        }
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
            put(t("web_search", "Search live internet for news, cricket, facts, or current info.", listOf("query" to "Search query"), listOf("query")))
            put(t("get_weather", "Get live current weather for any city.", listOf("city" to "City name"), listOf("city")))
            put(t("get_device_status", "Get current time, date, day, and battery percentage.", emptyList(), emptyList()))
            put(t("set_alarm", "Set an alarm.", listOf("hour" to "Hour 0-23", "minute" to "Minute 0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set a timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Turn torch on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "Control music: play, pause, next, previous.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open any installed app like YouTube, Gmail, Chrome, Instagram, Spotify.", listOf("app_name" to "App name"), listOf("app_name")))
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
            put(t("make_call", "Call contact. Set speakerphone=true for loudspeaker.", listOf("contact_name" to "Name", "speakerphone" to "Loudspeaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS to contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("open_whatsapp", "Open WhatsApp chat to contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
        }
    }

    fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
        val acc = BaarishAccessibilityService.instance
        return when (name) {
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
        val q = rawText.trim().lowercase()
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
        if (q.startsWith("open ")) { val res = launchApp(q.removePrefix("open ").trim()); if (!res.contains("not found")) return res }
        return quickFreeLookup(rawText)
    }

    fun openGoogleSearch(query: String): String {
        val url = "https://www.google.com/search?q=${Uri.encode(query)}"
        val gApp = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { setPackage("com.google.android.googlequicksearchbox") }
        if (context.packageManager.resolveActivity(gApp, 0) != null) safeStart(gApp) else safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return "The AI servers are busy right now, so I searched Google for you!"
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
        return quickFreeLookup(query) ?: openGoogleSearch(query)
    }

    @Suppress("DEPRECATION")
    private fun setLegacySpeaker(am: AudioManager) { am.isSpeakerphoneOn = true }

    @Suppress("DEPRECATION")
    private fun getLegacySms(): SmsManager = SmsManager.getDefault()

    private fun enableSpeakerAfterDial() {
        Thread {
            try {
                Thread.sleep(1900)
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
                } else setLegacySpeaker(am)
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
        return BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }.also { c.disconnect() }
    }

    private fun launchApp(query: String): String {
        val q = when (query.trim().lowercase()) { "yt" -> "youtube"; "mail", "mails", "email" -> "gmail"; else -> query.trim().lowercase() }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q } ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) } ?: return "App '$query' not found."
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return "Cannot open ${match.loadLabel(pm)}."
        safeStart(launch); try { Thread.sleep(1000) } catch (_: Exception) {}
        return "Opened ${match.loadLabel(pm)}."
    }

    private fun contactTool(name: String, args: JSONObject): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission not granted."
        val q = args.optString("contact_name").trim().lowercase()
        val exact = mutableListOf<Pair<String, String>>(); val starts = mutableListOf<Pair<String, String>>(); val contains = mutableListOf<Pair<String, String>>(); val seen = mutableSetOf<String>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME); val numi = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val n = c.getString(ni) ?: continue; val num = c.getString(numi) ?: continue; val l = n.lowercase()
                if (seen.add(l)) when { l == q -> exact.add(n to num); l.startsWith(q) -> starts.add(n to num); l.contains(q) -> contains.add(n to num) }
            }
        }
        val matches = when { exact.isNotEmpty() -> exact; starts.isNotEmpty() -> starts; else -> contains }
        if (matches.isEmpty()) return "No contact found matching '$q'."
        if (matches.size > 1) return "Multiple contacts matched: ${matches.take(4).joinToString(", ") { it.first }}. Ask which one."
        val (mName, num) = matches.first(); val msg = args.optString("message").trim()
        return when (name) {
            "make_call" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "Call permission not granted."
                val spk = args.optBoolean("speakerphone", false)
                safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num")))
                if (spk) enableSpeakerAfterDial()
                if (spk) "Calling $mName on speakerphone." else "Calling $mName now."
            }
            "send_sms" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return "SMS permission not granted."
                try {
                    val sm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java) else getLegacySms()
                    if (msg.length > 160) sm.sendMultipartTextMessage(num, null, sm.divideMessage(msg), null, null) else sm.sendTextMessage(num, null, msg, null, null)
                    "SMS sent to $mName."
                } catch (_: Exception) { "Could not send SMS. Enable Allow restricted settings for Baarish." }
            }
            else -> {
                var d = num.replace(Regex("[^0-9+]"), "").removePrefix("+")
                if (d.length == 10) d = "91$d" else if (d.startsWith("0") && d.length == 11) d = "91" + d.substring(1)
                safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$d&text=${Uri.encode(msg)}"))); "Opened WhatsApp for $mName."
            }
        }
    }
}
