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
            put(t("emergency_call", "Dial emergency number 100, 108, or 112.", listOf("number" to "100, 108, or 112", "speakerphone" to "Speaker"), listOf("number"), mapOf("speakerphone" to "boolean")))
            put(t("speed_dial", "Call a saved speed dial slot or name.", listOf("query" to "Slot or name, or empty to list"), emptyList()))
            put(t("set_reminder", "Set reminder to call, message, or do a task at a time.", listOf("task_type" to "call, message, or task", "target" to "Person or task", "message_text" to "Msg if message", "label" to "Label", "delay_minutes" to "Minutes from now", "at_time" to "HH:mm or YYYY-MM-DD HH:mm"), listOf("task_type", "target"), mapOf("delay_minutes" to "integer")))
            put(t("maps_search", "Search Google Maps for food, places, or start navigation.", listOf("query" to "Place or food search", "navigate" to "true for directions"), listOf("query"), mapOf("navigate" to "boolean")))
            put(t("delete_file", "Delete a file by name.", listOf("file_name" to "Filename"), listOf("file_name")))
            put(t("set_phone_screen_timeout", "Change system phone screen sleep timeout in minutes.", listOf("minutes" to "1, 2, 5, or 10"), listOf("minutes"), mapOf("minutes" to "integer")))
            put(t("linkedin_assistant", "Open LinkedIn, read notifications/messages, or draft/post.", listOf("action" to "open, notifications, messages, draft, post", "post_text" to "Post text"), listOf("action")))
            put(t("create_note", "Fix grammar and save a note into Notes app.", listOf("title" to "Title", "content" to "Polished note"), listOf("content")))
            put(t("calculate_math", "Evaluate math/percentage expressions accurately.", listOf("expression" to "Expression"), listOf("expression")))
            put(t("record_call", "Start or stop call recording.", listOf("start" to "true/false"), listOf("start"), mapOf("start" to "boolean")))
            put(t("manage_email", "Read Gmail inbox/spam, search, or write/draft/send mail.", listOf("action" to "inbox, spam, search, write, draft, send", "query" to "Query", "to_email" to "To", "subject" to "Sub", "body" to "Body"), listOf("action")))
            put(t("calendar_manage", "List, add, edit, or delete Google Calendar events.", listOf("action" to "list, add, edit, delete", "title" to "Title", "start_datetime" to "YYYY-MM-DD HH:mm", "duration_mins" to "Mins", "location" to "Place", "target_event" to "ID/Title", "days_ahead" to "Days"), listOf("action"), mapOf("duration_mins" to "integer", "days_ahead" to "integer")))
            put(t("adjust_brightness", "Increase or decrease screen brightness (default 10%).", listOf("direction" to "increase/decrease", "percent" to "10"), listOf("direction"), mapOf("percent" to "integer")))
            put(t("adjust_volume", "Increase or decrease volume (default 5).", listOf("direction" to "increase/decrease", "steps" to "5", "stream" to "media, ring, alarm, call"), listOf("direction"), mapOf("steps" to "integer")))
            put(t("set_ringer_mode", "Set ringer: vibrate, silent, or sound.", listOf("mode" to "vibrate, silent, sound"), listOf("mode")))
            put(t("bluetooth_control", "Turn Bluetooth on/off, list paired, or connect.", listOf("action" to "on, off, connect", "device_name" to "Device"), listOf("action")))
            put(t("toggle_wifi", "Wi-Fi on or off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("toggle_dnd", "Do Not Disturb on or off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("lock_screen", "Lock phone screen.", emptyList(), emptyList()))
            put(t("read_notifications", "Read current notifications.", emptyList(), emptyList()))
            put(t("whatsapp_call", "WhatsApp voice/video call.", listOf("contact_name" to "Name", "video_call" to "Video", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("video_call" to "boolean", "speakerphone" to "boolean")))
            put(t("whatsapp_message", "Send WhatsApp message.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("whatsapp_view_status", "Open WhatsApp status, like, reply.", listOf("contact_name" to "Name", "like_status" to "Like", "reply_text" to "Reply"), emptyList(), mapOf("like_status" to "boolean")))
            put(t("save_contact", "Save new contact.", listOf("name" to "Name", "phone_number" to "Number"), listOf("name", "phone_number")))
            put(t("search_contacts", "Search saved contacts.", listOf("query" to "Name"), listOf("query")))
            put(t("make_call", "SIM phone call.", listOf("contact_name" to "Name/digits", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("dial_number", "Open dial pad or call digits.", listOf("phone_number" to "Digits", "call_now" to "Call"), listOf("phone_number"), mapOf("call_now" to "boolean")))
            put(t("toggle_airplane_mode", "Airplane Mode on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("toggle_hotspot", "Hotspot on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("save_memory", "Remember personal fact.", listOf("key" to "Label", "value" to "Fact"), listOf("key", "value")))
            put(t("web_search", "Search live web.", listOf("query" to "Query"), listOf("query")))
            put(t("get_weather", "Live weather for city.", listOf("city" to "City"), listOf("city")))
            put(t("get_device_status", "Current time, date, battery.", emptyList(), emptyList()))
            put(t("set_alarm", "Set alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Torch on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "Music: play, pause, next, previous.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open any installed app.", listOf("app_name" to "App name"), listOf("app_name")))
            put(t("open_youtube", "Open YouTube search.", listOf("query" to "Query"), listOf("query")))
            put(t("read_screen", "Read numbered UI items.", emptyList(), emptyList()))
            put(t("tap_id", "Click item [number].", listOf("id" to "ID"), listOf("id"), mapOf("id" to "integer")))
            put(t("tap_element", "Tap item by text.", listOf("text" to "Text"), listOf("text")))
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
            "emergency_call" -> ContactTools.contactTool(context, "make_call", JSONObject().put("contact_name", args.optString("number")).put("speakerphone", args.optBoolean("speakerphone", true)))
            "speed_dial" -> ReminderHelper.callSpeedDial(context, args.optString("query"))
            "set_reminder" -> ReminderHelper.scheduleReminder(context, args.optString("task_type", "task"), args.optString("target"), args.optString("message_text"), args.optString("label"), args.optInt("delay_minutes", 0), args.optString("at_time"))
            "maps_search" -> SystemTools.mapsSearch(context, args.optString("query"), args.optBoolean("navigate", false))
            "delete_file" -> SystemTools.deleteFileByName(context, args.optString("file_name"))
            "set_phone_screen_timeout" -> SystemTools.setPhoneScreenTimeout(context, args.optInt("minutes", 2))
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
            "get_device_status" -> "Current time: ${SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())}. Battery: ${(context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%."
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
            "read_screen" -> acc?.readScreenSummary() ?: "Screen Control is OFF."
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
        if (q.contains("speed dial")) return ReminderHelper.callSpeedDial(context, q)
        if (q.contains("brightness")) return SystemTools.adjustBrightness(context, if (q.contains("decrease") || q.contains("lower") || q.contains("down")) "decrease" else "increase", 10)
        if (q.contains("volume")) return SystemTools.adjustVolume(context, if (q.contains("decrease") || q.contains("lower") || q.contains("down")) "decrease" else "increase", 5)
        if (q.contains("vibrate") || q.contains("silent mode") || q.contains("sound mode")) return SystemTools.setRingerMode(context, if (q.contains("vibrate")) "vibrate" else i
