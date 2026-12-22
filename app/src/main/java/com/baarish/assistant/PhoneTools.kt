package com.baarish.assistant

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.*
import android.media.*
import android.net.Uri
import android.os.*
import android.provider.*
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import org.json.*
import java.io.*
import java.net.*
import java.text.SimpleDateFormat
import java.util.*

class PhoneTools(private val ctx: Context) {
    private val mh = Handler(Looper.getMainLooper())
    private fun safeStart(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mh.post { try { (BaarishAccessibilityService.instance ?: ctx).startActivity(i) } catch (_: Exception) { try { ctx.startActivity(i) } catch (_: Exception) {} } }
    }

    fun buildToolSpecs(openAi: Boolean): JSONArray {
        fun t(n: String, d: String, p: List<Pair<String, String>>, r: List<String>, ty: Map<String, String> = emptyMap()): JSONObject {
            val po = JSONObject()
            p.forEach { (k, desc) -> val rt = ty[k] ?: "string"; po.put(k, JSONObject().put("type", if (openAi) rt.lowercase() else rt.uppercase()).put("description", desc)) }
            val fn = JSONObject().put("name", n).put("description", d).put("parameters", JSONObject().put("type", if (openAi) "object" else "OBJECT").put("properties", po).put("required", JSONArray(r)))
            return if (openAi) JSONObject().put("type", "function").put("function", fn) else fn
        }
        return JSONArray().apply {
            put(t("dial_number", "Open dialer or call.", listOf("phone_number" to "Digits", "call_now" to "Dial"), listOf("phone_number"), mapOf("call_now" to "boolean")))
            put(t("web_search", "Search web.", listOf("query" to "Query"), listOf("query")))
            put(t("get_weather", "City weather.", listOf("city" to "City"), listOf("city")))
            put(t("get_device_status", "Time, date, battery.", emptyList(), emptyList()))
            put(t("set_alarm", "Set alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set timer.", listOf("seconds" to "Sec", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Torch on/off.", listOf("turn_on" to "Bool"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "play/pause/next/prev.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open app.", listOf("app_name" to "Name"), listOf("app_name")))
            put(t("open_youtube", "Search YT.", listOf("query" to "Query"), listOf("query")))
            put(t("compose_email", "Compose email.", listOf("to_email" to "To", "subject" to "Sub", "body" to "Body"), listOf("to_email", "subject", "body")))
            put(t("read_screen", "Read screen.", emptyList(), emptyList()))
            put(t("tap_id", "Click ID.", listOf("id" to "ID"), listOf("id"), mapOf("id" to "integer")))
            put(t("tap_element", "Tap text.", listOf("text" to "Text"), listOf("text")))
            put(t("tap_coordinates", "Tap %.", listOf("x_percent" to "X", "y_percent" to "Y", "long_press" to "Hold", "double_tap" to "Double"), listOf("x_percent", "y_percent"), mapOf("x_percent" to "number", "y_percent" to "number", "long_press" to "boolean", "double_tap" to "boolean")))
            put(t("swipe_screen", "Swipe.", listOf("direction" to "Dir"), listOf("direction")))
            put(t("type_text", "Type text.", listOf("text" to "Text", "field_hint" to "Hint", "submit" to "Enter"), listOf("text"), mapOf("submit" to "boolean")))
            put(t("scroll_screen", "Scroll.", listOf("direction" to "Dir"), listOf("direction")))
            put(t("press_navigation", "Nav action.", listOf("action" to "Action"), listOf("action")))
            put(t("make_call", "Call contact.", listOf("contact_name" to "Name", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("open_whatsapp", "WhatsApp.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
        }
    }

    fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
        val acc = BaarishAccessibilityService.instance
        return when (name) {
            "dial_number" -> {
                val d = args.optString("phone_number").replace(Regex("[^0-9+*#]"), "")
                if (d.isEmpty()) return "No valid phone number."
                if (args.optBoolean("call_now", false) && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) { safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$d"))); "Calling $d." }
                else { safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$d"))); "Opened dialer with $d." }
            }
            "web_search" -> runWebSearch(args.optString("query"), provider, apiKey)
            "get_weather" -> fetchWeather(args.optString("city"))
            "get_device_status" -> {
                val now = SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                "Time: $now. Battery: ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (bm.isCharging) " (charging)" else ""}."
            }
            "set_alarm" -> {
                val h = args.optInt("hour", 7).coerceIn(0, 23); val m = args.optInt("minute", 0).coerceIn(0, 59)
                safeStart(Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, h); putExtra(AlarmClock.EXTRA_MINUTES, m); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
                String.format(Locale.US, "Alarm set for %02d:%02d.", h, m)
            }
            "set_timer" -> {
                val s = args.optInt("seconds", 60).coerceAtLeast(1)
                safeStart(Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, s); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
                "Timer set for $s seconds."
            }
            "toggle_flashlight" -> {
                val on = args.optBoolean("turn_on", true)
                try {
                    val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return "No flash."
                    cm.setTorchMode(id, on); if (on) "Flashlight on." else "Flashlight off."
                } catch (_: Exception) { "Failed to toggle flash." }
            }
            "media_control" -> {
                val c = when (args.optString("action").lowercase()) { "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, c)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, c)); "Done."
            }
            "open_app" -> launchApp(args.optString("app_name"))
            "open_youtube" -> {
                val q = args.optString("query"); val u = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")
                val yt = Intent(Intent.ACTION_VIEW, u).apply { setPackage("com.google.android.youtube") }
                safeStart(if (ctx.packageManager.resolveActivity(yt, 0) != null) yt else Intent(Intent.ACTION_VIEW, u)); "Opened YouTube for '$q'."
            }
            "compose_email" -> { safeStart(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(args.optString("to_email"))}?subject=${Uri.encode(args.optString("subject"))}&body=${Uri.encode(args.optString("body"))}"))); "Opened email." }
            "read_screen" -> acc?.readScreenSummary() ?: "Accessibility OFF."
            "tap_id" -> if (acc?.tapById(args.optInt("id", -1)) == true) "Tapped." else "Not found."
            "tap_element" -> if (acc?.tapByText(args.optString("text")) == true) "Tapped." else "Not found."
            "tap_coordinates" -> if (acc?.tapPercent(args.optDouble("x_percent", 50.0).toFloat(), args.optDouble("y_percent", 50.0).toFloat(), args.optBoolean("long_press", false), args.optBoolean("double_tap", false)) == true) "Done." else "Touch failed."
            "swipe_screen" -> if (acc?.swipeGesture(args.optString("direction", "up")) == true) "Swiped." else "Swipe failed."
            "type_text" -> if (acc?.typeText(args.optString("text"), args.optString("field_hint", ""), args.optBoolean("submit", false)) == true) "Typed." else "No input."
            "scroll_screen" -> if (acc?.scrollScreen(args.optString("direction", "down")) == true) "Scrolled." else "Could not scroll."
            "press_navigation" -> { if (acc == null) return "Accessibility OFF."; acc.pressNav(args.optString("action", "back")); "Done." }
            "make_call", "send_sms", "open_whatsapp" -> contactTool(name, args)
            else -> "Unknown tool."
        }
    }

    fun tryDirectFallback(raw: String): String? {
        val q = raw.trim().lowercase(); val d = raw.replace(Regex("[^0-9]"), "")
        if ((q.contains("dial") || q.contains("pad") || q.contains("type")) && d.length >= 6) return execute("dial_number", JSONObject().put("phone_number", d).put("call_now", false), "", "")
        if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if ((q.contains("time") || q.contains("battery") || q.contains("date")) && q.length < 45) return execute("get_device_status", JSONObject(), "", "")
        if (q.contains("weather") && q.contains(" in ")) { val c = q.substringAfter(" in ").trim(' ', '?', '.', '!').split(" ").take(2).joinToString(" "); if (c.isNotEmpty()) return fetchWeather(c) }
        if (q.contains("youtube")) { val s = q.substringAfter("search ", "").ifEmpty { q.substringAfter("play ", "") }.replace("on youtube", "").trim(); return if (s.isNotEmpty() && !s.contains("youtube")) execute("open_youtube", JSONObject().put("query", s), "", "") else launchApp("youtube") }
        if (q.startsWith("call ") || q.contains(" ko call")) {
            val spk = q.contains("speaker")
            val n = q.replace("on speakerphone", "").replace("on speaker", "").replace("loudspeaker", "").replace("speaker", "").replace("ko call karo", "").replace("ko call", "").removePrefix("call ").trim()
            if (n.isNotEmpty()) return contactTool("make_call", JSONObject().put("contact_name", n).put("speakerphone", spk))
        }
        if (q.contains("next song")) return execute("media_control", JSONObject().put("action", "next"), "", "")
        if (q.contains("pause music") || q.contains("pause song")) return execute("media_control", JSONObject().put("action", "pause"), "", "")
        if (q.startsWith("open ")) { val r = launchApp(q.removePrefix("open ").trim()); if (!r.contains("not found", true)) return r }
        return quickFreeLookup(raw)
    }

    fun openGoogleSearch(q: String): String {
        val u = Uri.parse("https://www.google.com/search?q=${Uri.encode(q)}")
        val g = Intent(Intent.ACTION_VIEW, u).apply { setPackage("com.google.android.googlequicksearchbox") }
        safeStart(if (ctx.packageManager.resolveActivity(g, 0) != null) g else Intent(Intent.ACTION_VIEW, u))
        return "Searched Google for you!"
    }

    private fun quickFreeLookup(q: String): String? = try {
        JSONObject(httpGet("https://api.duckduckgo.com/?q=${Uri.encode(q)}&format=json&no_html=1&skip_disambig=1")).optString("AbstractText", "").takeIf { it.isNotEmpty() }
            ?: JSONObject(httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/${Uri.encode(q.trim().replace(" ", "_"))}")).optString("extract", "").takeIf { it.isNotEmpty() }
    } catch (_: Exception) { null }

    private fun runWebSearch(q: String, provider: String, apiKey: String): String {
        if (provider == "gemini" && apiKey.isNotEmpty()) try {
            val c = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey").openConnection() as HttpURLConnection).apply { requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); connectTimeout = 8000; readTimeout = 15000; doOutput = true }
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", "Summarize: $q"))))).put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject()))).toString()) }
            if (c.responseCode in 200..299) { val ans = JSONObject(BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text", "") ?: ""; c.disconnect(); if (ans.isNotEmpty()) return ans } else c.disconnect()
        } catch (_: Exception) {}
        return quickFreeLookup(q) ?: openGoogleSearch(q)
    }

    @Suppress("DEPRECATION") private fun setLegacySpeaker(am: AudioManager) { am.isSpeakerphoneOn = true }
    @Suppress("DEPRECATION") private fun getLegacySms(): SmsManager = SmsManager.getDefault()

    private fun enableSpeakerAfterDial() {
        Thread { try { Thread.sleep(1900); val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager; am.mode = AudioManager.MODE_IN_COMMUNICATION; if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) } else setLegacySpeaker(am) } catch (_: Exception) {} }.start()
    }

    private fun fetchWeather(city: String): String = try {
        val loc = JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1")).optJSONArray("results")?.optJSONObject(0) ?: return "City not found."
        val cur = JSONObject(httpGet("https://api.open-meteo.com/v1/forecast?latitude=${loc.getDouble("latitude")}&longitude=${loc.getDouble("longitude")}&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m")).getJSONObject("current")
        "Weather in ${loc.optString("name", city)}: ${cur.optDouble("temperature_2m")}°C, humidity ${cur.optInt("relative_humidity_2m")}%, wind ${cur.optDouble("wind_speed_10m")} km/h."
    } catch (_: Exception) { "Could not fetch weather." }

    private fun httpGet(u: String): String {
        val c = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 10000; setRequestProperty("User-Agent", "BaarishAI/1.0") }
        return BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }.also { c.disconnect() }
    }

    private fun launchApp(query: String): String {
        val q = when (query.trim().lowercase()) { "yt" -> "youtube"; "mail", "email" -> "gmail"; else -> query.trim().lowercase() }
        val pm = ctx.packageManager; val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val m = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q } ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
        return m?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName)?.let { i -> safeStart(i); "Opened ${it.loadLabel(pm)}." } } ?: "App '$query' not found."
    }

    private fun findContactNumber(name: String): String? {
        val d = name.replace(Regex("[^0-9+]"), ""); if (d.length >= 7) return d
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null)?.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    private fun contactTool(action: String, args: JSONObject): String {
        val name = args.optString("contact_name").trim(); val num = findContactNumber(name) ?: return "Contact '$name' not found."
        return when (action) {
            "make_call" -> { val spk = args.optBoolean("speakerphone", false); if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) { safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num"))); if (spk) enableSpeakerAfterDial(); "Calling $name." } else { safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num"))); "Opened dialer." } }
            "send_sms" -> { val msg = args.optString("message").trim(); if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) { try { (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ctx.getSystemService(SmsManager::class.java) else getLegacySms()).sendTextMessage(num, null, msg, null, null); "SMS sent." } catch (_: Exception) { "SMS failed." } } else { safeStart(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$num")).apply { putExtra("sms_body", msg) }); "Opened SMS." } }
            "open_whatsapp" -> { val u = Uri.parse("https://api.whatsapp.com/send?phone=${num.replace(Regex("[^0-9]"), "")}&text=${Uri.encode(args.optString("message").trim())}"); val i = Intent(Intent.ACTION_VIEW, u).apply { setPackage("com.whatsapp") }; safeStart(if (ctx.packageManager.resolveActivity(i, 0) != null) i else Intent(Intent.ACTION_VIEW, u)); "Opened WhatsApp." }
            else -> "Unknown."
        }
    }
}
