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
            put(t("linkedin_assistant", "Open LinkedIn, read notifications/messages, or draft/publish a LinkedIn post.", listOf("action" to "open, notifications, messages, draft, or post", "post_text" to "Post text if drafting/posting"), listOf("action")))
            put(t("create_note", "Correct grammar/spelling and save a note into the phone's Notes/Notepad app.", listOf("title" to "Short note title", "content" to "Corrected full note text"), listOf("content")))
            put(t("calculate_math", "Accurately evaluate any math expression, percentage, or calculation.", listOf("expression" to "Math expression e.g. 18% of 4500 + 250"), listOf("expression")))
            put(t("record_call", "Start or stop recording the active phone call.", listOf("start" to "true to record, false to stop"), listOf("start"), mapOf("start" to "boolean")))
            put(t("manage_email", "Read Gmail inbox/important/spam, search emails, or write/draft/send email.", listOf("action" to "inbox, spam, search, write, draft, or send", "query" to "Search query", "to_email" to "Recipient", "subject" to "Subject", "body" to "Body"), listOf("action")))
            put(t("calendar_manage", "Read, add, edit, or delete Google Calendar events.", listOf("action" to "list, add, edit, or delete", "title" to "Event title", "start_datetime" to "YYYY-MM-DD HH:MM", "duration_mins" to "Minutes", "location" to "Location", "target_event" to "Existing event ID/title", "days_ahead" to "Days"), listOf("action"), mapOf("duration_mins" to "integer", "days_ahead" to "integer")))
            put(t("adjust_brightness", "Increase or decrease screen brightness (default 10%).", listOf("direction" to "increase or decrease", "percent" to "Percent step (default 10)"), listOf("direction"), mapOf("percent" to "integer")))
            put(t("adjust_volume", "Increase or decrease phone volume (default 5 steps).", listOf("direction" to "increase or decrease", "steps" to "Steps (default 5)", "stream" to "media, ring, alarm, call"), listOf("direction"), mapOf("steps" to "integer")))
            put(t("set_ringer_mode", "Set ringer mode: vibrate, silent, or sound.", listOf("mode" to "vibrate, silent, or sound"), listOf("mode")))
            put(t("bluetooth_control", "Turn Bluetooth on/off, list paired devices, or connect.", listOf("action" to "on, off, or connect", "device_name" to "Device name"), listOf("action")))
            put(t("toggle_wifi", "Turn Wi-Fi on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("toggle_dnd", "Turn Do Not Disturb on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("lock_screen", "Lock the phone screen.", emptyList(), emptyList()))
            put(t("read_notifications", "Read current phone notifications.", emptyList(), emptyList()))
            put(t("whatsapp_call", "WhatsApp voice or video call.", listOf("contact_name" to "Name", "video_call" to "Video", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("video_call" to "boolean", "speakerphone" to "boolean")))
            put(t("whatsapp_message", "Send WhatsApp message to contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("whatsapp_view_status", "Open WhatsApp status, like, and comment.", listOf("contact_name" to "Name or empty", "like_status" to "Like", "reply_text" to "Reply"), emptyList(), mapOf("like_status" to "boolean")))
            put(t("save_contact", "Save new contact name and number.", listOf("name" to "Name", "phone_number" to "Number"), listOf("name", "phone_number")))
            put(t("search_contacts", "Search saved contacts.", listOf("query" to "Name"), listOf("query")))
            put(t("make_call", "SIM phone call. speakerphone=true for loudspeaker.", listOf("contact_name" to "Name or digits", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS to contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("dial_number", "Open dialing pad with digits or call.", listOf("phone_number" to "Digits", "call_now" to "Call"), listOf("phone_number"), mapOf("call_now" to "boolean")))
            put(t("toggle_airplane_mode", "Turn Airplane Mode ON or OFF.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("toggle_hotspot", "Turn Mobile Hotspot ON or OFF.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("save_memory", "Remember a personal fact permanently.", listOf("key" to "Label", "value" to "Fact"), listOf("key", "value")))
            put(t("web_search", "Search live web for news, cricket, facts.", listOf("query" to "Query"), listOf("query")))
            put(t("get_weather", "Get live weather for a city.", listOf("city" to "City"), listOf("city")))
            put(t("get_device_status", "Get current time, date, day, battery.", emptyList(), emptyList()))
            put(t("set_alarm", "Set alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Turn torch on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "Music: play, pause, next, previous.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open any installed app.", listOf("app_name" to "App name"), listOf("app_name")))
            put(t("open_youtube", "Open YouTube and search.", listOf("query" to "Query"), listOf("query")))
            put(t("read_screen", "Read numbered UI items on screen.", emptyList(), emptyList()))
            put(t("tap_id", "Click item [number] from read_screen.", listOf("id" to "ID"), listOf("id"), mapOf("id" to "integer")))
            put(t("tap_element", "Tap item matching text.", listOf("text" to "Text"), listOf("text")))
            put(t("tap_coordinates", "Tap/long_press/double_tap at %.", listOf("x_percent" to "X", "y_percent" to "Y", "long_press" to "Hold", "double_tap" to "Double"), listOf("x_percent", "y_percent"), mapOf("x_percent" to "number", "y_percent" to "number", "long_press" to "boolean", "double_tap" to "boolean")))
            put(t("swipe_screen", "Swipe: up, down, left, right.", listOf("direction" to "Dir"), listOf("direction")))
            put(t("type_text", "Type into input box.", listOf("text" to "Text", "field_hint" to "Hint", "submit" to "Enter"), listOf("text"), mapOf("submit" to "boolean")))
            put(t("scroll_screen", "Scroll up or down.", listOf("direction" to "Dir"), listOf("direction")))
            put(t("press_navigation", "back, home, recents, notifications, quick_settings, screenshot.", listOf("action" to "Action"), listOf("action")))
        }
    }

    fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
        brain.recordHabit(name)
        val acc = BaarishAccessibilityService.instance
        return when (name) {
            "linkedin_assistant" -> OfficeTools.linkedinAssistant(context, args.optString("action", "open"), args.optString("post_text"))
            "create_note" -> OfficeTools.createNote(context, args.optString("title"), args.optString("content"))
            "calculate_math" -> OfficeTools.evaluateMath(args.optString("expression"))
            "record_call" -> OfficeTools.recordCall(context, args.optBoolean("start", true))
            "manage_email" -> OfficeTools.manageEmail(context, args.optString("action", "inbox"), args.optString("query"), args.optString("to_email"), args.optString("subject"), args.optString("body"))
            "calendar_manage" -> when (args.optString("action", "list").lowercase()) {
                "add" -> CalendarTools.addEvent(context, args.optString("title"), args.optString("start_datetime"), args.optInt("duration_mins", 60), args.optString("location"))
                "edit" -> CalendarTools.editEvent(context, args.optString("target_event"), args.optString("title"), args.optString("start_datetime"), args.optInt("duration_mins", 60), args.optString("location"))
                "delete" -> CalendarTools.deleteEvent(context, args.optString("target_event").ifBlank { args.optString("title") })
                else -> CalendarTools.listEvents(context, args.optInt("days_ahead", 7))
            }
            "adjust_brightness" -> SystemTools.adjustBrightness(context, args.optString("direction", "increase"), args.optInt("percent", 10))
            "adjust_volume" -> SystemTools.adjustVolume(context, args.optString("direction", "increase"), args.optInt("steps", 5), args.optString("stream", "media"))
            "set_ringer_mode" -> SystemTools.setRingerMode(context, args.optString("mode", "sound"))
            "bluetooth_control" -> SystemTools.bluetoothControl(context, args.optString("action", "on"), args.optString("device_name", ""))
            "toggle_wifi" -> SystemTools.toggleWifi(context, args.optBoolean("turn_on", true))
            "toggle_dnd" -> SystemTools.toggleDnd(context, args.optBoolean("turn_on", true))
            "lock_screen" -> SystemTools.lockScreen()
            "read_notifications" -> SystemTools.readNotifications()
            "toggle_airplane_mode" -> SystemTools.toggleAirplaneMode(context, args.optBoolean("turn_on", true))
            "toggle_hotspot" -> SystemTools.toggleHotspot(context, args.optBoolean("turn_on", true))
            "whatsapp_call" -> WhatsAppTools.callContact(context, args.optString("contact_name"), args.optBoolean("video_call", false), args.optBoolean("speakerphone", false))
            "whatsapp_message" -> WhatsAppTools.sendMessage(context, args.optString("contact_name"), args.optString("message"))
            "whatsapp_view_status" -> WhatsAppTools.viewStatus(context, args.optString("contact_name"), args.optBoolean("like_status", false), args.optString("reply_text"))
            "save_contact" -> ContactTools.saveContact(context, args.optString("name"), args.optString("phone_number"))
            "search_contacts" -> ContactTools.searchContactsText(context, args.optString("query"))
            "save_memory" -> { val k = args.optString("key").trim(); val v = args.optString("value").trim(); if (k.isNotEmpty() && v.isNotEmpty()) { brain.saveFact(k, v); "Remembered." } else "Nothing saved." }
            "dial_number" -> {
                val digits = args.optString("phone_number").replace(Regex("[^0-9+*#]"), "")
                if (digits.isEmpty()) return "No valid phone number."
                if (args.optBoolean("call_now", false) && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    ContactTools.safeStart(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits"))); "Calling $digits."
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
                    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return "No flashlight."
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
            "read_screen" -> acc?.readScreenSummary() ?: "Screen Control (Accessibility) is OFF."
            "tap_id" -> if (acc?.tapById(args.optInt("id", -1)) == true) { try { Thread.sleep(750) } catch (_: Exception) {}; "Tapped." } else "Item not found."
            "tap_element" -> if (acc?.tapByText(args.optString("text")) == true) { try { Thread.sleep(800) } catch (_: Exception) {}; "Tapped." } else "Not found."
            "tap_coordinates" -> if (acc?.tapPercent(args.optDouble("x_percent", 50.0).toFloat(), args.optDouble("y_percent", 50.0).toFloat(), args.optBoolean("long_press", false), args.optBoolean("double_tap", false)) == true) { try { Thread.sleep(700) } catch (_: Exception) {}; "Done." } else "Touch failed."
            "swipe_screen" -> if (acc?.swipeGesture(args.optString("direction", "up")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Swiped." } else "Swipe failed."
            "type_text" -> if (acc?.typeText(args.optString("text"), args.optString("field_hint", ""), args.optBoolean("submit", false)) == true) "Typed." else "No input field."
            "scroll_screen" -> if (acc?.scrollScreen(args.optString("direction", "down")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Scrolled." } else "Could not scroll."
            "press_navigation" -> { if (acc == null) return "Screen Control is OFF."; acc.pressNav(args.optString("action", "back")); "Done." }
            "make_call", "send_sms" -> ContactTools.contactTool(context, name, args)
            else -> "Unknown tool."
        }
    }

    fun tryDirectFallback(rawText: String): String? {
        val q = rawText.trim().lowercase().replace(" my ", " ").replace(" the ", " ").replace("linkdin", "linkedin")
        val rawDigits = rawText.replace(Regex("[^0-9]"), "")
        if (q.contains("brightness")) return SystemTools.adjustBrightness(context, if (q.contains("decrease") || q.contains("lower") || q.contains("down")) "decrease" else "increase", 10)
        if (q.contains("volume")) return SystemTools.adjustVolume(context, if (q.contains("decrease") || q.contains("lower") || q.contains("down")) "decrease" else "increase", 5)
        if (q.contains("vibrate") || q.contains("silent mode") || q.contains("sound mode")) return SystemTools.setRingerMode(context, if (q.contains("vibrate")) "vibrate" else if (q.contains("silent")) "silent" else "sound")
        if (q.contains("airplane") || q.contains("aeroplane") || q.contains("flight mode")) return SystemTools.toggleAirplaneMode(context, !q.contains("off"))
        if (q.contains("hotspot")) return SystemTools.toggleHotspot(context, !q.contains("off"))
        if (q.contains("record") && q.contains("call")) return OfficeTools.recordCall(context, !q.contains("stop"))
        if ((q.contains("dial") || q.contains("pad") || q.contains("type")) && rawDigits.length >= 6) return execute("dial_number", JSONObject().put("phone_number", rawDigits).put("call_now", false), "", "")
        if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if ((q.contains("time") || q.contains("battery") || q.contains("date")) && q.length < 45) return execute("get_device_status", JSONObject(), "", "")
        if (q.contains("weather") && q.contains(" in ")) { val city = q.substringAfter(" in ").trim(' ', '?', '.', '!').split(" ").take(2).joinToString(" "); if (city.isNotEmpty()) return NetTools.fetchWeather(city) }
        if (q.contains("youtube") && q.split(" ").size <= 4) return ContactTools.launchApp(context, "youtube")
        if ((q.startsWith("call ") || q.contains(" ko call")) && !q.contains("whatsapp")) {
            val spk = q.contains("speaker") || q.contains("loudspeaker")
            val name = q.replace("loudspe
