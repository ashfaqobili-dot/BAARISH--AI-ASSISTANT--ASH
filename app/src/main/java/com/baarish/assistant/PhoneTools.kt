package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhoneTools(private val context: Context) {

    val brain = MemoryBrain(context)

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
            put(t("whatsapp_call", "Make a WhatsApp voice or video call to a contact.", listOf("contact_name" to "Contact name", "video_call" to "true for video", "speakerphone" to "true for loudspeaker"), listOf("contact_name"), mapOf("video_call" to "boolean", "speakerphone" to "boolean")))
            put(t("whatsapp_message", "Send a WhatsApp message to any contact.", listOf("contact_name" to "Contact name", "message" to "Message text"), listOf("contact_name", "message")))
            put(t("whatsapp_view_status", "Open WhatsApp status, view a contact's status, optionally like and reply.", listOf("contact_name" to "Contact name or empty", "like_status" to "true to like", "reply_text" to "Comment text"), emptyList(), mapOf("like_status" to "boolean")))
            put(t("save_contact", "Save a new contact name and phone number.", listOf("name" to "Contact name", "phone_number" to "Phone number"), listOf("name", "phone_number")))
            put(t("search_contacts", "Look up saved phone contacts by name.", listOf("query" to "Name to search"), listOf("query")))
            put(t("make_call", "Make a normal SIM phone call. speakerphone=true for loudspeaker.", listOf("contact_name" to "Contact name or digits", "speakerphone" to "Loudspeaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS to a contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("dial_number", "Open dialing pad with number typed or call digits.", listOf("phone_number" to "Digits", "call_now" to "true to dial"), listOf("phone_number"), mapOf("call_now" to "boolean")))
            put(t("toggle_airplane_mode", "Turn Airplane / Aeroplane / Flight Mode ON or OFF.", listOf("turn_on" to "true for ON, false for OFF"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("toggle_hotspot", "Turn Mobile Hotspot ON or OFF.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("save_memory", "Remember a personal fact permanently.", listOf("key" to "Label", "value" to "Fact"), listOf("key", "value")))
            put(t("web_search", "Search live web for news, cricket, or facts.", listOf("query" to "Query"), listOf("query")))
            put(t("get_weather", "Get live weather for a city.", listOf("city" to "City"), listOf("city")))
            put(t("get_device_status", "Get current time, date, day, and battery.", emptyList(), emptyList()))
            put(t("set_alarm", "Set an alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set a timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Turn torch on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "Music: play, pause, next, previous.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open any app like WhatsApp, YouTube, Gmail, Chrome, Phone.", listOf("app_name" to "App name"), listOf("app_name")))
            put(t("open_youtube", "Open YouTube and search for a video.", listOf("query" to "Query"), listOf("query")))
            put(t("compose_email", "Compose an email.", listOf("to_email" to "To", "subject" to "Subject", "body" to "Body"), listOf("to_email", "subject", "body")))
            put(t("read_screen", "Read numbered buttons, icons, inputs on screen.", emptyList(), emptyList()))
            put(t("tap_id", "Click item [number] from read_screen.", listOf("id" to "Number ID"), listOf("id"), mapOf("id" to "integer")))
            put(t("tap_element", "Tap button matching text.", listOf("text" to "Visible text"), listOf("text")))
            put(t("tap_coordinates", "Tap/long_press/double_tap at screen %.", listOf("x_percent" to "X 1-99", "y_percent" to "Y 1-99", "long_press" to "Hold", "double_tap" to "Double"), listOf("x_percent", "y_percent"), mapOf("x_percent" to "number", "y_percent" to "number", "long_press" to "boolean", "double_tap" to "boolean")))
            put(t("swipe_screen", "Swipe: up, down, left, right.", listOf("direction" to "Direction"), listOf("direction")))
            put(t("type_text", "Type into input box on screen.", listOf("text" to "Text", "field_hint" to "Hint", "submit" to "Enter"), listOf("text"), mapOf("submit" to "boolean")))
            put(t("scroll_screen", "Scroll screen up or down.", listOf("direction" to "up or down"), listOf("direction")))
            put(t("press_navigation", "back, home, recents, notifications, quick_settings, screenshot.", listOf("action" to "Action"), listOf("action")))
        }
    }

    fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
        brain.recordHabit(name)
        val acc = BaarishAccessibilityService.instance
        return when (name) {
            "whatsapp_call" -> WhatsAppTools.callContact(context, args.optString("contact_name"), args.optBoolean("video_call", false), args.optBoolean("speakerphone", false))
            "whatsapp_message" -> WhatsAppTools.sendMessage(context, args.optString("contact_name"), args.optString("message"))
            "whatsapp_view_status" -> WhatsAppTools.viewStatus(context, args.optString("contact_name"), args.optBoolean("like_status", false), args.optString("reply_text"))
            "save_contact" -> ContactTools.saveContact(context, args.optString("name"), args.optString("phone_number"))
            "search_contacts" -> ContactTools.searchContactsText(context, args.optString("query"))
            "save_memory" -> {
                val k = args.optString("key").trim(); val v = args.optString("value").trim()
                if (k.isNotEmpty() && v.isNotEmpty()) { brain.saveFact(k, v); "Remembered: $k = $v." } else "Nothing saved."
            }
            "toggle_airplane_mode" -> toggleAirplaneMode(args.optBoolean("turn_on", true))
            "toggle_hotspot" -> toggleHotspot(args.optBoolean("turn_on", true))
            "dial_number" -> {
                val digits = args.optString("phone_number").replace(Regex("[^0-9+*#]"), "")
                if (digits.isEmpty()) return "No valid phone number found."
                if (args.optBoolean("call_now", false) && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    ContactTools.safeStart(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits"))); "Calling $digits now."
                } else { ContactTools.safeStart(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))); "Opened dialing pad with $digits." }
            }
            "web_search" -> NetTools.webSearch(args.optString("query"), provider, apiKey)
            "get_weather" -> NetTools.fetchWeather(args.optString("city"))
            "get_device_status" -> {
                val now = SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                "Current time: $now. Battery: ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (bm.isCharging) " (charging)" else ""}."
            }
            "set_alarm" -> {
                val h = args.optInt("hour", 7).coerceIn(0, 23); val m = args.optInt("minute", 0).coerceIn(0, 59)
                ContactTools.safeStart(context, Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, h); putExtra(AlarmClock.EXTRA_MINUTES, m); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
                String.format(Locale.US, "Alarm set for %02d:%02d.", h, m)
            }
            "set_timer" -> {
                val sec = args.optInt("seconds", 60).coerceAtLeast(1)
                ContactTools.safeStart(context, Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, sec); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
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
                val code = when (args.optString("action").lowercase()) { "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); "Done."
            }
            "open_app" -> ContactTools.launchApp(context, args.optString("app_name"))
            "open_youtube" -> {
                val q = args.optString("query")
                val yt = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")).apply { setPackage("com.google.android.youtube") }
                ContactTools.safeStart(context, if (context.packageManager.resolveActivity(yt, 0) != null) yt else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
                try { Thread.sleep(1000) } catch (_: Exception) {}; "Opened YouTube search for '$q'."
            }
            "compose_email" -> {
                ContactTools.safeStart(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(args.optString("to_email"))}?subject=${Uri.encode(args.optString("subject"))}&body=${Uri.encode(args.optString("body"))}")))
                "Opened email compose window."
            }
            "read_screen" -> acc?.readScreenSummary() ?: "Screen Control (Accessibility) is OFF."
            "tap_id" -> if (acc?.tapById(args.optInt("id", -1)) == true) { try { Thread.sleep(750) } catch (_: Exception) {}; "Tapped." } else "Item not found."
            "tap_element" -> if (acc?.tapByText(args.optString("text")) == true) { try { Thread.sleep(800) } catch (_: Exception) {}; "Tapped." } else "Not found on screen."
            "tap_coordinates" -> if (acc?.tapPercent(args.optDouble("x_percent", 50.0).toFloat(), args.optDouble("y_percent", 50.0).toFloat(), args.optBoolean("long_press", false), args.optBoolean("double_tap", false)) == true) { try { Thread.sleep(700) } catch (_: Exception) {}; "Done." } else "Touch failed."
            "swipe_screen" -> if (acc?.swipeGesture(args.optString("direction", "up")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Swiped." } else "Swipe failed."
            "type_text" -> if (acc?.typeText(args.optString("text"), args.optString("field_hint", ""), args.optBoolean("submit", false)) == true) "Typed." else "No input field."
            "scroll_screen" -> if (acc?.scrollScreen(args.optString("direction", "down")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Scrolled." } else "Could not scroll."
            "press_navigation" -> { if (acc == null) return "Screen Control is OFF."; acc.pressNav(args.optString("action", "back")); "Done." }
            "make_call", "send_sms" -> ContactTools.contactTool(context, name, args)
            else -> "Unknown tool."
        }
    }

    private fun toggleAirplaneMode(turnOn: Boolean): String {
        val isOn = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        if (isOn == turnOn) return "Airplane mode is already ${if (turnOn) "on" else "off"}."
        val acc = BaarishAccessibilityService.instance
        if (acc == null) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            return "Opened Airplane Mode settings. Turn on Finger Control so I can tap it automatically!"
        }
        acc.pressNav("quick_settings")
        try { Thread.sleep(800) } catch (_: Exception) {}
        val qs = acc.readScreenSummary().lowercase()
        val label = listOf("Airplane mode", "Aeroplane mode", "Flight mode").firstOrNull { qs.contains(it.lowercase()) }
        if (label != null && acc.tapByText(label)) {
            try { Thread.sleep(450) } catch (_: Exception) {}; acc.pressNav("back")
            return if (turnOn) "Airplane mode turned on." else "Airplane mode turned off."
        }
        ContactTools.safeStart(context, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        try { Thread.sleep(1000) } catch (_: Exception) {}
        val scr = acc.readScreenSummary()
        val row = scr.lines().firstOrNull { (it.contains("airplane", true) || it.contains("aeroplane", true) || it.contains("flight", true)) && (it.contains("[ON]") || it.contains("[OFF]")) }
        val id = row?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
        if (id != null && acc.tapById(id)) return if (turnOn) "Airplane mode turned on." else "Airplane mode turned off."
        return "Opened Airplane Mode settings."
    }

    private fun toggleHotspot(turnOn: Boolean): String {
        val acc = BaarishAccessibilityService.instance
        if (acc == null) {
            ContactTools.safeStart(context, Intent("android.settings.TETHER_SETTINGS"))
            return "Opened Hotspot settings. Enable Finger Control so I can tap it automatically!"
        }
        acc.pressNav("quick_settings")
        try { Thread.sleep(800) } catch (_: Exception) {}
        val qs = acc.readScreenSummary().lowercase()
        if (qs.contains("hotspot") && acc.tapByText("Hotspot")) {
            try { Thread.sleep(400) } catch (_: Exception) {}; acc.pressNav("back")
            return if (turnOn) "Hotspot toggled on." else "Hotspot toggled off."
        }
        ContactTools.safeStart(context, Intent("android.settings.TETHER_SETTINGS"))
        try { Thread.sleep(1000) } catch (_: Exception) {}
        val scr = acc.readScreenSummary().lowercase()
        if (scr.contains("wi-fi hotspot")) acc.tapByText("Wi-Fi hotspot") else if (scr.contains("personal hotspot")) acc.tapByText("Personal hotspot") else if (scr.contains("portable hotspot")) acc.tapByText("Portable hotspot")
        try { Thread.sleep(700) } catch (_: Exception) {}
        val sw = acc.readScreenSummary().lines().firstOrNull { it.contains("[ON]") || it.contains("[OFF]") }
        val id = sw?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
        if (id != null) {
            val isOn = sw.contains("[ON]")
            if ((turnOn && !isOn) || (!turnOn && isOn)) { acc.tapById(id); return if (turnOn) "Hotspot turned on." else "Hotspot turned off." }
            return if (turnOn) "Hotspot is already on." else "Hotspot is already off."
        }
        return "Opened Hotspot settings."
    }

    fun tryDirectFallback(rawText: String): String? {
        val q = rawText.trim().lowercase().replace(" my ", " ").replace(" the ", " ")
        val rawDigits = rawText.replace(Regex("[^0-9]"), "")
        if (q.contains("airplane") || q.contains("aeroplane") || q.contains("flight mode")) return execute("toggle_airplane_mode", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if (q.contains("hotspot")) return execute("toggle_hotspot", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if ((q.contains("dial") || q.contains("pad") || q.contains("type")) && rawDigits.length >= 6) return execute("dial_number", JSONObject().put("phone_number", rawDigits).put("call_now", false), "", "")
        if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if ((q.contains("time") || q.contains("battery") || q.contains("date")) && q.length < 45) return execute("get_device_status", JSONObject(), "", "")
        if (q.contains("weather") && q.contains(" in ")) { val city = q.substringAfter(" in ").trim(' ', '?', '.', '!').split(" ").take(2).joinToString(" "); if (city.isNotEmpty()) return NetTools.fetchWeather(city) }
        if (q.contains("youtube") && q.split(" ").size <= 4) return ContactTools.launchApp(context, "youtube")
        if ((q.startsWith("call ") || q.contains(" ko call")) && !q.contains("whatsapp")) {
            val spk = q.contains("speaker") || q.contains("loudspeaker")
            val name = q.replace("loudspeaker mein", "").replace("on speakerphone", "").replace("on speaker", "").replace("loudspeaker", "").replace("speaker", "").replace("ko call karo", "").replace("ko call", "").removePrefix("call ").replace("please", "").trim()
            if (name.isNotEmpty()) return ContactTools.contactTool(context, "make_call", JSONObject().put("contact_name", name).put("speakerphone", spk))
        }
        if ((q.startsWith("open ") || q.startsWith("launch ")) && !q.contains(" and ") && q.split(" ").size <= 3) {
            return ContactTools.launchApp(context, q.removePrefix("open ").removePrefix("launch ").removeSuffix(" app").trim())
        }
        return null
    }
}
