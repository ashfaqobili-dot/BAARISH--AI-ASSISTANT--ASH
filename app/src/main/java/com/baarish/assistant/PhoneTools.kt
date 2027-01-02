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

  fun buildToolSpecs(openAi: Boolean, userQuery: String = ""): JSONArray {
    val allowed = selectRelevantTools(userQuery)
    fun t(name: String, desc: String, props: List<Pair<String, String>>, req: List<String>, types: Map<String, String> = emptyMap()): JSONObject? {
      if (allowed != null && name !in allowed) return null
      val po = JSONObject()
      props.forEach { (k, d) ->
        val rt = types[k] ?: "string"
        po.put(k, JSONObject().put("type", if (openAi) rt.lowercase() else rt.uppercase()).put("description", d))
      }
      val fn = JSONObject().put("name", name).put("description", desc).put("parameters", JSONObject().put("type", if (openAi) "object" else "OBJECT").put("properties", po).put("required", JSONArray(req)))
      return if (openAi) JSONObject().put("type", "function").put("function", fn) else fn
    }
    return JSONArray().apply {
      fun add(obj: JSONObject?) { if (obj != null) put(obj) }
      add(t("toggle_wifi", "Wi-Fi on/off, list networks, or connect.", listOf("action" to "on, off, or connect", "network_name" to "Wi-Fi name", "password" to "Password"), listOf("action")))
      add(t("emergency_call", "Dial 100, 108, or 112.", listOf("number" to "100, 108, or 112", "speakerphone" to "Speaker"), listOf("number"), mapOf("speakerphone" to "boolean")))
      add(t("speed_dial", "Call speed dial slot/name.", listOf("query" to "Slot/name or empty"), emptyList()))
      add(t("set_reminder", "Set call/message/task reminder.", listOf("task_type" to "call, message, or task", "target" to "Person/task", "message_text" to "Msg", "label" to "Label", "delay_minutes" to "Mins", "at_time" to "HH:mm or YYYY-MM-DD HH:mm"), listOf("task_type", "target"), mapOf("delay_minutes" to "integer")))
      add(t("maps_search", "Search Google Maps or start navigation.", listOf("query" to "Place/address", "navigate" to "Directions/Start"), listOf("query"), mapOf("navigate" to "boolean")))
      add(t("delete_file", "Delete file by name.", listOf("file_name" to "Filename"), listOf("file_name")))
      add(t("set_phone_screen_timeout", "Screen sleep timeout in mins.", listOf("minutes" to "1, 2, 5, or 10"), listOf("minutes"), mapOf("minutes" to "integer")))
      add(t("linkedin_assistant", "LinkedIn open/read/search/post.", listOf("action" to "open, notifications, messages, search, draft, post", "post_text" to "Post text", "query" to "Search query"), listOf("action")))
      add(t("create_note", "Fix grammar and save note.", listOf("title" to "Title", "content" to "Note"), listOf("content")))
      add(t("calculate_math", "Evaluate math expression.", listOf("expression" to "Expression"), listOf("expression")))
      add(t("record_call", "Start/stop call recording.", listOf("start" to "true/false"), listOf("start"), mapOf("start" to "boolean")))
      add(t("manage_email", "Read/unread/reply/search/write/send Gmail.", listOf("action" to "inbox, unread, spam, search, read, reply, write, draft, send", "query" to "Query", "to_email" to "Name/Email", "subject" to "Sub", "body" to "Body"), listOf("action")))
      add(t("calendar_manage", "List/add/edit/delete Calendar events.", listOf("action" to "list, add, edit, delete", "title" to "Title", "start_datetime" to "YYYY-MM-DD HH:mm", "duration_mins" to "Mins", "location" to "Place", "target_event" to "ID/Title", "days_ahead" to "Days"), listOf("action"), mapOf("duration_mins" to "integer", "days_ahead" to "integer")))
      add(t("adjust_brightness", "Adjust brightness.", listOf("direction" to "increase/decrease", "percent" to "10"), listOf("direction"), mapOf("percent" to "integer")))
      add(t("adjust_volume", "Adjust volume.", listOf("direction" to "increase/decrease", "steps" to "5", "stream" to "media, ring, alarm, call"), listOf("direction"), mapOf("steps" to "integer")))
      add(t("set_ringer_mode", "Set ringer mode.", listOf("mode" to "vibrate, silent, sound"), listOf("mode")))
      add(t("bluetooth_control", "Bluetooth on/off/connect.", listOf("action" to "on, off, connect", "device_name" to "Device"), listOf("action")))
      add(t("toggle_dnd", "Do Not Disturb on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
      add(t("lock_screen", "Lock phone screen.", emptyList(), emptyList()))
      add(t("read_notifications", "Read and summarize notifications.", emptyList(), emptyList()))
      add(t("whatsapp_call", "WhatsApp voice/video call.", listOf("contact_name" to "Name", "video_call" to "Video", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("video_call" to "boolean", "speakerphone" to "boolean")))
      add(t("whatsapp_message", "Send WhatsApp message.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
      add(t("whatsapp_view_status", "Open, like, or reply to WhatsApp status.", listOf("contact_name" to "Name", "like_status" to "Like", "reply_text" to "Reply"), emptyList(), mapOf("like_status" to "boolean")))
      add(t("whatsapp_upload_status", "Upload WhatsApp status step-by-step.", listOf("mode" to "ask, text, or media", "content" to "Text or caption", "confirm_post" to "Post now"), listOf("mode"), mapOf("confirm_post" to "boolean")))
      add(t("whatsapp_read_chats", "Open and summarize WhatsApp group or chat.", listOf("target_chat" to "Group/person or empty"), emptyList()))
      add(t("whatsapp_unread_digest", "Digest unread WhatsApp chats & missed calls.", listOf("include_calls" to "Include calls"), emptyList(), mapOf("include_calls" to "boolean")))
      add(t("whatsapp_search_chat", "Search keyword inside a WhatsApp chat.", listOf("contact_name" to "Chat/group", "keyword" to "Keyword"), listOf("contact_name", "keyword")))
      add(t("whatsapp_send_location", "Send current or live location on WhatsApp.", listOf("contact_name" to "Name", "live_minutes" to "0=current, 15/60/480=live"), listOf("contact_name"), mapOf("live_minutes" to "integer")))
      add(t("whatsapp_save_number", "Save unknown number from screen to Contacts.", listOf("contact_name" to "Name to save"), listOf("contact_name")))
      add(t("whatsapp_group_action", "Mute group or react to last message.", listOf("group_name" to "Group/chat", "action" to "mute or react", "extra" to "8 hours/1 week/Always or emoji"), listOf("group_name", "action")))
      add(t("save_contact", "Save new contact.", listOf("name" to "Name", "phone_number" to "Number"), listOf("name", "phone_number")))
      add(t("search_contacts", "Search saved contacts.", listOf("query" to "Name"), listOf("query")))
      add(t("make_call", "SIM phone call.", listOf("contact_name" to "Name/digits", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
      add(t("send_sms", "Send SMS.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
      add(t("dial_number", "Open dial pad or call digits.", listOf("phone_number" to "Digits", "call_now" to "Call"), listOf("phone_number"), mapOf("call_now" to "boolean")))
      add(t("toggle_airplane_mode", "Airplane Mode on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
      add(t("toggle_hotspot", "Hotspot on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
      add(t("save_memory", "Remember personal fact.", listOf("key" to "Label", "value" to "Fact"), listOf("key", "value")))
      add(t("web_search", "Search live web.", listOf("query" to "Query"), listOf("query")))
      add(t("get_weather", "Live weather for city.", listOf("city" to "City"), listOf("city")))
      add(t("get_device_status", "Current time, date, battery.", emptyList(), emptyList()))
      add(t("set_alarm", "Set alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
      add(t("set_timer", "Set timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
      add(t("toggle_flashlight", "Torch on/off.", listOf("turn_on" to "true/false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
      add(t("media_control", "Music play/pause/next/prev.", listOf("action" to "Action"), listOf("action")))
      add(t("neptune_music", "Open/play/control music in NepTune.", listOf("action" to "open, play, pause, next, previous, stop, shuffle, repeat, like, playlists", "query" to "Song/artist/playlist"), listOf("action")))
      add(t("spotify_music", "Open/play/search/control Spotify.", listOf("action" to "play, pause, next, previous, stop, open", "query" to "Song/artist/playlist"), listOf("action")))
      add(t("open_app", "Open any installed app and see its screen.", listOf("app_name" to "App name"), listOf("app_name")))
      add(t("open_youtube", "Play/search/control YouTube.", listOf("query" to "Query", "action" to "play, search, pause, resume, next, skip_ad, like"), emptyList()))
      add(t("instagram_assistant", "Control Instagram Reels, DMs, Stories, Feed, Search, Profile, Follow & Uploads.", listOf("action" to "reels_open, reels_next, reels_prev, reels_like, reels_save, reels_comment, reels_share, dm_inbox, dm_read, dm_send, feed, like_post, story, story_like, story_next, notifications, search, profile, follow, upload", "target" to "Username or Post/Story/Reel", "text" to "DM/comment/caption", "count" to "Reels count", "confirm" to "Post now"), listOf("action"), mapOf("count" to "integer", "confirm" to "boolean")))
      add(t("daily_briefing", "Get full morning/night briefing (weather, calendar, money, notifications).", listOf("city" to "City or empty"), emptyList()))
      add(t("expense_udhaar", "Log expenses or udhaar (money owed).", listOf("action" to "add_expense, summary, add_udhaar, settle_udhaar, list_udhaar", "amount" to "Amount", "item_or_note" to "Item/note", "person" to "Person", "owes_me" to "True if they owe user", "period" to "today, week, month"), listOf("action"), mapOf("amount" to "number", "owes_me" to "boolean")))
      add(t("voice_macro", "Run/save voice routine (sleep, gym, driving, study, or custom).", listOf("action" to "run, save, stop_focus", "name" to "Macro name", "steps" to "Steps if saving", "minutes" to "Study mins"), listOf("action", "name"), mapOf("minutes" to "integer")))
      add(t("take_selfie", "Open camera with timer & tap shutter.", listOf("delay_seconds" to "Countdown secs", "front_camera" to "Front selfie camera"), emptyList(), mapOf("delay_seconds" to "integer", "front_camera" to "boolean")))
      add(t("comfort_care", "Dim screen, DND on, calming music when tired/stressed.", listOf("play_music" to "Start music"), emptyList(), mapOf("play_music" to "boolean")))
      add(t("check_link_safety", "Check if a URL/clipboard link is phishing or safe.", listOf("url" to "URL or empty to check clipboard"), emptyList()))
      add(t("phone_security_audit", "Audit phone security (lock screen, ADB, VPN).", emptyList(), emptyList()))
      add(t("laptop_control", "Pair or send command to BaarishDesktop on your laptop.", listOf("action" to "command or pair", "command" to "Task/question for laptop", "ip" to "Laptop IP", "pin" to "Bridge PIN"), listOf("action")))
      add(t("morning_routine", "Schedule or cancel daily JARVIS morning wake-up briefing.", listOf("action" to "set or cancel", "hour" to "0-23", "minute" to "0-59"), listOf("action"), mapOf("hour" to "integer", "minute" to "integer")))
      add(t("read_screen", "Read numbered UI items.", emptyList(), emptyList()))
      add(t("tap_id", "Click item [number].", listOf("id" to "ID"), listOf("id"), mapOf("id" to "integer")))
      add(t("tap_element", "Tap item by text (auto-scrolls).", listOf("text" to "Text"), listOf("text")))
      add(t("tap_coordinates", "Tap/hold/double tap at %.", listOf("x_percent" to "X", "y_percent" to "Y", "long_press" to "Hold", "double_tap" to "Double"), listOf("x_percent", "y_percent"), mapOf("x_percent" to "number", "y_percent" to "number", "long_press" to "boolean", "double_tap" to "boolean")))
      add(t("swipe_screen", "Swipe up/down/left/right.", listOf("direction" to "Dir"), listOf("direction")))
      add(t("type_text", "Type into input box (auto-opens search if needed).", listOf("text" to "Text", "field_hint" to "Hint", "submit" to "Enter"), listOf("text"), mapOf("submit" to "boolean")))
      add(t("scroll_screen", "Scroll up or down.", listOf("direction" to "Dir"), listOf("direction")))
      add(t("press_navigation", "back/home/recents/notifications/quick_settings/screenshot.", listOf("action" to "Action"), listOf("action")))
    }
  }
  private fun selectRelevantTools(rawQuery: String): Set<String>? {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return null
    val picked = HashSet<String>()
    val screenTools = listOf("read_screen", "tap_id", "tap_element", "tap_coordinates", "swipe_screen", "type_text", "scroll_screen", "press_navigation")
    fun hasAny(vararg words: String): Boolean = words.any { q.contains(it) }

    if (hasAny("call", "dial", "phone", "ring", "sim", "speed dial", "speedial", "emergency", "100", "108", "112", "sms", "text ", "message", "contact", "number", "save ", "record")) {
      picked += listOf("make_call", "speed_dial", "dial_number", "emergency_call", "search_contacts", "save_contact", "send_sms", "record_call")
    }
    if (hasAny("whatsapp", "wa ", "what's up", "whats up", "status", "group", "unread", "digest", "catch me up", "location", "mute", "react", "save this number", "save number")) {
      picked += listOf("whatsapp_message", "whatsapp_call", "whatsapp_view_status", "whatsapp_upload_status", "whatsapp_read_chats", "whatsapp_unread_digest", "whatsapp_search_chat", "whatsapp_send_location", "whatsapp_save_number", "whatsapp_group_action", "read_notifications", "search_contacts", "save_contact")
      picked += screenTools
    }
    if (hasAny("insta", "instagram", "reel", "reels", "dm", "story", "stories", "follow", "feed")) {
      picked += listOf("instagram_assistant", "open_app", "read_notifications"); picked += screenTools
    }
    if (hasAny("briefing", "good morning", "good night", "my day", "morning", "routine", "wake up", "today")) {
      picked += listOf("daily_briefing", "morning_routine", "get_device_status", "calendar_manage", "get_weather", "read_notifications")
    }
    if (hasAny("link", "url", "phishing", "scam", "safe", "security", "audit", "vpn", "adb", "suspicious", "http")) {
      picked += listOf("check_link_safety", "phone_security_audit")
    }
    if (hasAny("laptop", "pc", "computer", "desktop", "pair", "pin")) {
      picked += listOf("laptop_control")
    }
    if (hasAny("spent", "spend", "expense", "money", "owe", "owes", "udhaar", "rupee", "rs", "budget", "settled")) {
      picked += listOf("expense_udhaar")
    }
    if (hasAny("mode", "macro", "routine", "study", "focus", "gym", "workout", "sleep", "driving", "bike", "teach")) {
      picked += listOf("voice_macro", "toggle_dnd", "bluetooth_control", "neptune_music", "adjust_brightness", "lock_screen", "set_alarm")
    }
    if (hasAny("selfie", "photo", "camera", "picture", "pic")) {
      picked += listOf("take_selfie", "open_app"); picked += screenTools
    }
    if (hasAny("tired", "exhausted", "stressed", "sad", "relax", "headache", "calm")) {
      picked += listOf("comfort_care", "neptune_music", "toggle_dnd", "adjust_brightness")
    }
    if (hasAny("wifi", "wi-fi", "bluetooth", "bt", "torch", "flash", "brightness", "volume", "sound", "silent", "vibrate", "ringer", "dnd", "dns", "disturb", "hotspot", "airplane", "aeroplane", "flight", "lock", "timeout", "sleep", "battery", "notification", "summary", "summarize")) {
      picked += listOf("toggle_wifi", "bluetooth_control", "toggle_flashlight", "adjust_brightness", "adjust_volume", "set_ringer_mode", "toggle_dnd", "toggle_hotspot", "toggle_airplane_mode", "lock_screen", "set_phone_screen_timeout", "get_device_status", "read_notifications")
    }
    if (hasAny("alarm", "timer", "remind", "reminder", "calendar", "event", "meeting", "schedule", "time", "date", "tomorrow", "wake")) {
      picked += listOf("set_alarm", "set_timer", "set_reminder", "calendar_manage", "get_device_status")
    }
    if (hasAny("music", "song", "neptune", "nep tune", "spotify", "spot if i", "play", "pause", "next", "prev", "previous", "track", "youtube", "yt", "video", "skip", "ad", "shuffle", "repeat", "subscribe", "comment", "like")) {
      picked += listOf("neptune_music", "spotify_music", "media_control", "open_youtube", "open_app"); picked += screenTools
    }
    if (hasAny("map", "maps", "navigate", "navigation", "directions", "route", "near me", "nearby", "distance", "restaurant", "hotel", "petrol", "hospital")) {
      picked += listOf("maps_search"); picked += screenTools
    }
    if (hasAny("mail", "email", "gmail", "inbox", "spam", "reply", "unread", "note", "notes", "linkedin", "linkdin", "post", "math", "calculate", "plus", "minus", "multiply", "divide", "delete", "file")) {
      picked += listOf("manage_email", "create_note", "linkedin_assistant", "calculate_math", "delete_file", "search_contacts", "read_notifications"); picked += screenTools
    }
    if (hasAny("weather", "temperature", "rain", "forecast", "search", "google", "who is", "what is", "news", "price", "score", "remember", "my name", "fact")) {
      picked += listOf("get_weather", "web_search", "save_memory", "open_app"); picked += screenTools
    }
    if (hasAny("open", "launch", "start", "app", "amazon", "flipkart", "zomato", "swiggy", "uber", "ola", "rapido", "chrome", "paytm", "gpay", "phonepe", "telegram", "snapchat", "settings", "gallery", "photos", "buy", "order", "book", "compare", "worth", "should i", "which is better", "pdf", "document", "question", "solve", "screen", "tap", "click", "press", "swipe", "scroll", "type", "enter", "back", "home", "recent", "screenshot", "quick settings", "read", "allow", "close")) {
      picked += listOf("open_app", "open_youtube", "neptune_music", "spotify_music", "instagram_assistant"); picked += screenTools
    }
    if (picked.isEmpty()) {
      return if (q.split(Regex("\\s+")).size <= 3) null else setOf("web_search", "save_memory", "get_device_status", "open_app", "read_screen", "tap_id", "tap_element", "type_text", "scroll_screen", "press_navigation")
    }
    return picked
  }
  fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
    brain.recordHabit(name)
    val acc = BaarishAccessibilityService.instance
    return when (name) {
      "toggle_wifi" -> {
        val act = args.optString("action", "").ifBlank { if (args.optBoolean("turn_on", true)) "on" else "off" }
        SystemTools.wifiControl(context, act, args.optString("network_name"), args.optString("password"))
      }
      "emergency_call" -> ContactTools.contactTool(context, "make_call", JSONObject().put("contact_name", args.optString("number")).put("speakerphone", args.optBoolean("speakerphone", true)))
      "speed_dial" -> ReminderHelper.callSpeedDial(context, args.optString("query"))
      "set_reminder" -> ReminderHelper.scheduleReminder(context, args.optString("task_type", "task"), args.optString("target"), args.optString("message_text"), args.optString("label"), args.optInt("delay_minutes", 0), args.optString("at_time"))
      "maps_search" -> SystemTools.mapsSearch(context, args.optString("query"), args.optBoolean("navigate", false))
      "delete_file" -> SystemTools.deleteFileByName(context, args.optString("file_name"))
      "set_phone_screen_timeout" -> SystemTools.setPhoneScreenTimeout(context, args.optInt("minutes", 2))
      "linkedin_assistant" -> OfficeTools.linkedinAssistant(context, args.optString("action", "open"), args.optString("post_text"), args.optString("query"))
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
      "toggle_dnd" -> SystemTools.toggleDnd(context, args.optBoolean("turn_on", true))
      "lock_screen" -> SystemTools.lockScreen()
      "read_notifications" -> SystemTools.readNotifications()
      "toggle_airplane_mode" -> SystemTools.toggleAirplaneMode(context, args.optBoolean("turn_on", true))
      "toggle_hotspot" -> SystemTools.toggleHotspot(context, args.optBoolean("turn_on", true))
      "whatsapp_call" -> WhatsAppTools.callContact(context, args.optString("contact_name"), args.optBoolean("video_call", false), args.optBoolean("speakerphone", false))
      "whatsapp_message" -> WhatsAppTools.sendMessage(context, args.optString("contact_name"), args.optString("message"))
      "whatsapp_view_status" -> WhatsAppTools.viewStatus(context, args.optString("contact_name"), args.optBoolean("like_status", false), args.optString("reply_text"))
      "whatsapp_upload_status" -> WhatsAppTools.uploadStatus(context, args.optString("mode", "ask"), args.optString("content"), args.optBoolean("confirm_post", false))
      "whatsapp_read_chats" -> WhatsAppTools.readChats(context, args.optString("target_chat"))
      "whatsapp_unread_digest" -> WhatsAppTools.unreadDigest(context, args.optBoolean("include_calls", true))
      "whatsapp_search_chat" -> WhatsAppTools.searchInChat(context, args.optString("contact_name"), args.optString("keyword"))
      "whatsapp_send_location" -> WhatsAppTools.sendLocation(context, args.optString("contact_name"), args.optInt("live_minutes", 0))
      "whatsapp_save_number" -> WhatsAppTools.saveCurrentNumber(context, args.optString("contact_name"))
      "whatsapp_group_action" -> WhatsAppTools.groupAction(context, args.optString("group_name"), args.optString("action"), args.optString("extra"))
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
      "media_control" -> dispatchMediaKey(args.optString("action", "play"))
      "neptune_music" -> AppAgentTools.neptunePro(context, args.optString("action", "open"), args.optString("query", ""))
      "spotify_music" -> AppAgentTools.spotifyPro(context, args.optString("action", "play"), args.optString("query", ""))
      "open_app" -> {
        val res = ContactTools.launchApp(context, args.optString("app_name"))
        if (acc != null && res.startsWith("Opened ")) "$res\n${acc.readScreenSummary()}" else res
      }
      "open_youtube" -> AppAgentTools.youtubePro(context, args.optString("action", "play"), args.optString("query", ""))
      "instagram_assistant" -> InstagramTools.handle(context, args.optString("action", "feed"), args.optString("target"), args.optString("text"), args.optInt("count", 1), args.optBoolean("confirm", false))
      "daily_briefing" -> UniqueTools.dailyBriefing(context, args.optString("city"), true)
      "expense_udhaar" -> when (args.optString("action", "summary").lowercase()) {
        "add_expense" -> UniqueTools.logExpense(context, args.optDouble("amount", 0.0), args.optString("item_or_note"))
        "add_udhaar" -> UniqueTools.addUdhaar(context, args.optString("person"), args.optDouble("amount", 0.0), args.optBoolean("owes_me", true), args.optString("item_or_note"))
        "settle_udhaar" -> UniqueTools.settleUdhaar(context, args.optString("person"))
        "list_udhaar" -> UniqueTools.listUdhaar(context)
        else -> UniqueTools.expenseSummary(context, args.optString("period", "week"))
      }
      "voice_macro" -> when (args.optString("action", "run").lowercase()) {
        "save" -> UniqueTools.saveCustomMacro(context, args.optString("name"), args.optString("steps"))
        "stop_focus" -> UniqueTools.stopFocus(context)
        else -> UniqueTools.runMacro(context, args.optString("name"), args.optInt("minutes", 45))
      }
      "take_selfie" -> UniqueTools.takeSelfie(context, args.optInt("delay_seconds", 3), args.optBoolean("front_camera", true))
      "comfort_care" -> UniqueTools.comfortCare(context, args.optBoolean("play_music", true))
      "check_link_safety" -> SecurityGuard.checkLinkSafety(context, args.optString("url"))
      "phone_security_audit" -> SecurityGuard.auditPhoneSecurity(context)
      "laptop_control" -> if (args.optString("action", "command").lowercase() == "pair") {
        LaptopBridge.configure(context, args.optString("ip"), args.optString("pin"))
      } else {
        LaptopBridge.sendCommand(context, args.optString("command"))
      }
      "morning_routine" -> if (args.optString("action", "set").lowercase() in listOf("cancel", "off", "stop", "disable")) {
        ReminderHelper.cancelMorningRoutine(context)
      } else {
        ReminderHelper.scheduleMorningRoutine(context, args.optInt("hour", 7), args.optInt("minute", 0))
      }
      "read_screen" -> acc?.readScreenSummary() ?: "Screen Control is OFF."
      "tap_id" -> if (acc?.tapById(args.optInt("id", -1)) == true) { try { Thread.sleep(750) } catch (_: Exception) {}; "Tapped." } else "Item not found."
      "tap_element" -> if (acc?.scrollAndTap(args.optString("text"), 2) == true) { try { Thread.sleep(800) } catch (_: Exception) {}; "Tapped." } else "Not found."
      "tap_coordinates" -> if (acc?.tapPercent(args.optDouble("x_percent", 50.0).toFloat(), args.optDouble("y_percent", 50.0).toFloat(), args.optBoolean("long_press", false), args.optBoolean("double_tap", false)) == true) { try { Thread.sleep(700) } catch (_: Exception) {}; "Done." } else "Touch failed."
      "swipe_screen" -> if (acc?.swipeGesture(args.optString("direction", "up")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Swiped." } else "Swipe failed."
      "type_text" -> if (acc?.typeText(args.optString("text"), args.optString("field_hint", ""), args.optBoolean("submit", false)) == true) "Typed." else "No input field."
      "scroll_screen" -> if (acc?.scrollScreen(args.optString("direction", "down")) == true) { try { Thread.sleep(600) } catch (_: Exception) {}; "Scrolled." } else "Could not scroll."
      "press_navigation" -> { if (acc == null) return "Screen Control is OFF."; acc.pressNav(args.optString("action", "back")); "Done." }
      "make_call", "send_sms" -> ContactTools.contactTool(context, name, args)
      else -> "Unknown tool."
    }
  }
  private fun dispatchMediaKey(action: String): String {
    val act = action.trim().lowercase()
    val code = when (act) {
      "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
      "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
      "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
      "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
      "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
      else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
    }
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
    am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    return when (act) {
      "next", "skip" -> "Skipped to next track."
      "previous", "prev", "back" -> "Playing previous track."
      "pause" -> "Music paused."
      "stop" -> "Music stopped."
      "play" -> "Playing music."
      else -> "Done."
    }
  }

  fun tryDirectFallback(rawText: String): String? {
    val cleanRaw = rawText.trim()
    val q = cleanRaw.lowercase().replace(Regex("\\s+"), " ").replace(" my ", " ").replace(" the ", " ").replace("linkdin", "linkedin").replace("nep tune", "neptune").replace("spot if i", "spotify").trim()
    if (q.isEmpty()) return null
    val rawDigits = cleanRaw.replace(Regex("[^0-9]"), "")
    val turnOff = q.contains("off") || q.contains("disable") || q.contains("stop") || q.contains("close")

    if (q.contains("speed dial") || q.contains("speedial")) return ReminderHelper.callSpeedDial(context, q)
    if (q == "call 100" || q == "call 108" || q == "call 112" || q.startsWith("emergency ")) {
      val num = listOf("100", "108", "112").firstOrNull { q.contains(it) } ?: "112"
      return execute("emergency_call", JSONObject().put("number", num).put("speakerphone", true), "", "")
    }
    if (q.contains("wi-fi") || q.contains("wifi")) { if (q.contains("connect")) return null; return SystemTools.wifiControl(context, if (turnOff) "off" else "on", "", "") }
    if (q.contains("bluetooth")) { if (q.contains("connect ")) return null; return SystemTools.bluetoothControl(context, if (turnOff) "off" else "on", "") }
    if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !turnOff), "", "")
    if (q.contains("do not disturb") || Regex("\\b(dnd|dns)\\b").containsMatchIn(q)) return SystemTools.toggleDnd(context, !turnOff)
    if (q.contains("hotspot")) return SystemTools.toggleHotspot(context, !turnOff)
    if (q.contains("airplane") || q.contains("aeroplane") || q.contains("flight mode")) return SystemTools.toggleAirplaneMode(context, !turnOff)
    if (q == "lock screen" || q == "lock phone") return SystemTools.lockScreen()
    if (q.contains("silent mode")) return SystemTools.setRingerMode(context, "silent")
    if (q.contains("vibrate mode")) return SystemTools.setRingerMode(context, "vibrate")
    if (q.contains("sound mode") || q.contains("ring mode") || q.contains("normal mode")) return SystemTools.setRingerMode(context, "sound")
    if (q.contains("brightness")) return SystemTools.adjustBrightness(context, if (q.contains("decrease") || q.contains("lower") || q.contains("down") || q.contains("dim") || q.contains("min")) "decrease" else "increase", if (q.contains("max") || q.contains("full") || q.contains("min")) 50 else 10)
    if (q.contains("volume") || q == "mute" || q == "unmute") return SystemTools.adjustVolume(context, if (q == "mute" || q.contains("decrease") || q.contains("lower") || q.contains("down")) "decrease" else "increase", if (q == "mute" || q.contains("max") || q.contains("full")) 15 else 5, "media")
    if (q in listOf("what time is it", "what's the time", "whats the time", "current time", "tell me time", "time", "what is the date", "today date", "battery", "battery percentage", "battery level")) return execute("get_device_status", JSONObject(), "", "")
    if (q.contains("link safe") || q.contains("check link") || q.contains("check url") || q.contains("phishing")) {
      val urlIn = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE).find(cleanRaw)?.value ?: ""
      return SecurityGuard.checkLinkSafety(context, urlIn)
    }
    if (q.contains("phone security") || q.contains("security audit") || q.contains("security check") || q.contains("audit phone")) {
      return SecurityGuard.auditPhoneSecurity(context)
    }
    Regex("(?:connect|pair) (?:laptop|pc) ([0-9.]+) pin (\\d+)").find(q)?.let { m ->
      return LaptopBridge.configure(context, m.groupValues[1], m.groupValues[2])
    }
    if (q.contains("laptop") || q.contains(" pc")) {
      return LaptopBridge.sendCommand(context, cleanRaw)
    }
    if (q.contains("cancel morning routine") || q.contains("stop morning routine") || q.contains("off morning routine")) {
      return ReminderHelper.cancelMorningRoutine(context)
    }
    if (q.contains("morning routine")) {
      val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(q)
      if (m != null) {
        var hr = m.groupValues[1].toIntOrNull() ?: 7
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val ap = m.groupValues[3]
        if (ap == "pm" && hr in 1..11) hr += 12
        if (ap == "am" && hr == 12) hr = 0
        return ReminderHelper.scheduleMorningRoutine(context, hr, min)
      }
      return ReminderHelper.scheduleMorningRoutine(context, 7, 0)
    }
    Regex("^(?:i )?spent (?:rs\\.?|₹)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:on|for)?\\s*(.*)$").find(q)?.let { m ->
      return UniqueTools.logExpense(context, m.groupValues[1].toDoubleOrNull() ?: 0.0, m.groupValues[2])
    }
    Regex("^([a-z0-9 ]+?) owes me (?:rs\\.?|₹)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:for )?(.*)$").find(q)?.let { m ->
      return UniqueTools.addUdhaar(context, m.groupValues[1], m.groupValues[2].toDoubleOrNull() ?: 0.0, true, m.groupValues[3])
    }
    Regex("^i owe ([a-z0-9 ]+?) (?:rs\\.?|₹)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:for )?(.*)$").find(q)?.let { m ->
      return UniqueTools.addUdhaar(context, m.groupValues[1], m.groupValues[2].toDoubleOrNull() ?: 0.0, false, m.groupValues[3])
    }
    if (q.contains("who owes me") || q.contains("udhaar list") || q.contains("pending udhaar")) return UniqueTools.listUdhaar(context)
    if (q.contains("how much did i spend") || q.contains("expense summary")) {
      val per = when { q.contains("today") -> "today"; q.contains("month") -> "month"; else -> "week" }
      return UniqueTools.expenseSummary(context, per)
    }
    if (q in listOf("stop study mode", "stop focus mode", "end study mode", "exit study mode")) return UniqueTools.stopFocus(context)
    if (q.contains("sleep mode") || q.contains("night mode")) return UniqueTools.runMacro(context, "sleep")
    if (q.contains("gym mode") || q.contains("workout mode")) return UniqueTools.runMacro(context, "gym")
    if (q.contains("driving mode") || q.contains("bike mode")) return UniqueTools.runMacro(context, "driving")
    if (q.contains("study mode") || q.contains("focus mode")) {
      val mins = Regex("(\\d+)\\s*(?:min|minute|minutes)").find(q)?.groupValues?.get(1)?.toIntOrNull() ?: 45
      return UniqueTools.runMacro(context, "study", mins)
    }
    if (q.contains("take selfie") || q.contains("take a selfie") || q.startsWith("take a photo") || q.startsWith("take photo")) {
      val sec = Regex("(\\d+)\\s*(?:sec|second|seconds)").find(q)?.groupValues?.get(1)?.toIntOrNull() ?: 3
      return UniqueTools.takeSelfie(context, sec, !q.contains("back") && !q.contains("rear"))
    }
    Regex("(?:set )?timer (?:for )?(\\d+)\\s*(second|seconds|sec|secs|minute|minutes|min|mins)").find(q)?.let { m ->
      val amt = m.groupValues[1].toIntOrNull() ?: return@let
      val secs = if (m.groupValues[2].startsWith("min")) amt * 60 else amt
      return execute("set_timer", JSONObject().put("seconds", secs), "", "")
    }
    Regex("(?:set )?alarm (?:for |at )?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(q)?.let { m ->
      var hr = m.groupValues[1].toIntOrNull() ?: return@let
      val min = m.groupValues[2].toIntOrNull() ?: 0; val ampm = m.groupValues[3]
      if (ampm == "pm" && hr in 1..11) hr += 12
      if (ampm == "am" && hr == 12) hr = 0
      if (hr in 0..23 && min in 0..59) return execute("set_alarm", JSONObject().put("hour", hr).put("minute", min), "", "")
    }
    if (q.contains("neptune")) {
      val pm = Regex("play (.+?) (?:on|in) neptune").find(q)
      if (pm != null) return AppAgentTools.neptunePro(context, "play", pm.groupValues[1])
      return AppAgentTools.neptunePro(context, if (q.contains("play")) "play" else "open", "")
    }
    if (q.contains("spotify")) {
      val pm = Regex("play (.+?) (?:on|in) spotify").find(q)
      if (pm != null) return AppAgentTools.spotifyPro(context, "play", pm.groupValues[1])
      return AppAgentTools.spotifyPro(context, if (q.contains("play")) "play" else "open", "")
    }
    if (q in listOf("play music", "play song", "resume music")) return dispatchMediaKey("play")
    if (q in listOf("pause music", "pause song", "stop music", "stop song")) return dispatchMediaKey(if (q.contains("stop")) "stop" else "pause")
    if (q in listOf("next song", "next track", "skip song", "skip track")) return dispatchMediaKey("next")
    if (q in listOf("previous song", "prev song", "previous track")) return dispatchMediaKey("previous")
    if (q in listOf("skip ad", "skip youtube ad", "skip the ad")) return AppAgentTools.youtubePro(context, "skip_ad", "")
    if (q in listOf("next reel", "scroll reel", "next reels")) return InstagramTools.reels(context, "next")
    if (q in listOf("previous reel", "prev reel")) return InstagramTools.reels(context, "prev")
    if (q in listOf("like reel", "like this reel")) return InstagramTools.reels(context, "like")
    if (q in listOf("save reel", "save this reel")) return InstagramTools.reels(context, "save")
    if (q in listOf("open reels", "watch reels")) return InstagramTools.reels(context, "open")
    if ((q.startsWith("call ") || q.startsWith("dial ")) && rawDigits.length >= 3 && q.none { it.isLetter() && it !in listOf('c', 'a', 'l', 'd', 'i', 'o', 'n', 's', 'p', 'e', 'k', 'r') }) {
      return ContactTools.contactTool(context, "make_call", JSONObject().put("contact_name", rawDigits).put("speakerphone", q.contains("speaker")))
    }
    if (q.startsWith("call ") && !q.contains("whatsapp") && !q.contains("video")) {
      val spk = q.contains("on speaker") || q.contains("speakerphone")
      val target = q.removePrefix("call ").replace("on speakerphone", "").replace("on speaker", "").trim()
      if (target.isNotEmpty() && ContactTools.findMatches(context, target).isNotEmpty()) return ContactTools.contactTool(context, "make_call", JSONObject().put("contact_name", target).put("speakerphone", spk))
    }
    Regex("^(?:send )?whatsapp (?:to )?([a-z0-9 ]+?) (?:saying|that|message) (.+)$").find(q)?.let { m ->
      val who = m.groupValues[1].trim(); val msg = m.groupValues[2].trim()
      if (msg.isNotEmpty() && ContactTools.findMatches(context, who).isNotEmpty()) return WhatsAppTools.sendMessage(context, who, msg)
    }
    Regex("^(?:send )?sms (?:to )?([a-z0-9 ]+?) (?:saying|that|message) (.+)$").find(q)?.let { m ->
      val who = m.groupValues[1].trim(); val msg = m.groupValues[2].trim()
      if (msg.isNotEmpty() && ContactTools.findMatches(context, who).isNotEmpty()) return ContactTools.contactTool(context, "send_sms", JSONObject().put("contact_name", who).put("message", msg))
    }
    if (q.startsWith("calculate ") || q.startsWith("what is ")) {
      val expr = q.removePrefix("calculate ").removePrefix("what is ").trim()
      if (expr.matches(Regex("[0-9.+\\-*/()\\s]+")) && expr.any { it in "+-*/" }) return OfficeTools.evaluateMath(expr)
    }
    Regex("^(?:play )?(.+?) on youtube$").find(q)?.let { m ->
      val ytQuery = m.groupValues[1].removePrefix("search ").trim()
      if (ytQuery.isNotEmpty()) return AppAgentTools.youtubePro(context, "play", ytQuery)
    }
    Regex("^(?:search )?youtube (?:for )?(.+)$").find(q)?.let { m ->
      val ytQuery = m.groupValues[1].trim()
      if (ytQuery.isNotEmpty()) return AppAgentTools.youtubePro(context, "search", ytQuery)
    }
    if (q.startsWith("open ") || q.startsWith("launch ")) {
      val targetApp = q.removePrefix("open ").removePrefix("launch ").removeSuffix(" app").trim()
      if (targetApp.isNotEmpty()) {
        val res = ContactTools.launchApp(context, targetApp)
        if (!res.contains("not found")) return res
      }
    }
    if (q in listOf("go back", "back")) return execute("press_navigation", JSONObject().put("action", "back"), "", "")
    if (q in listOf("go home", "home screen")) return execute("press_navigation", JSONObject().put("action", "home"), "", "")
    if (q in listOf("take screenshot", "screenshot")) return execute("press_navigation", JSONObject().put("action", "screenshot"), "", "")
    if (q == "read screen") return execute("read_screen", JSONObject(), "", "")
    if (q == "scroll down") return execute("scroll_screen", JSONObject().put("direction", "down"), "", "")
    if (q == "scroll up") return execute("scroll_screen", JSONObject().put("direction", "up"), "", "")
    return null
  }
}
    
