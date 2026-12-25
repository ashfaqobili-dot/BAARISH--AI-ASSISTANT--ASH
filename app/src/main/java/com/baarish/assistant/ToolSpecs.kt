package com.baarish.assistant
import org.json.JSONArray
import org.json.JSONObject

object ToolSpecs {
fun build(openAi: Boolean): JSONArray {
fun t(n: String, d: String, p: List<Pair<String, String>>, r: List<String>, ty: Map<String, String> = emptyMap()): JSONObject {
val po = JSONObject()
p.forEach { (k, v) -> val rt = ty[k] ?: "string"; po.put(k, JSONObject().put("type", if (openAi) rt.lowercase() else rt.uppercase()).put("description", v)) }
val fn = JSONObject().put("name", n).put("description", d).put("parameters", JSONObject().put("type", if (openAi) "object" else "OBJECT").put("properties", po).put("required", JSONArray(r)))
return if (openAi) JSONObject().put("type", "function").put("function", fn) else fn
}
return JSONArray().apply {
put(t("emergency_call", "Call 100/108/112 emergency. Ask who & situation first if empty.", listOf("number" to "100/108/112", "situation" to "Situation"), emptyList()))
put(t("speed_dial", "Speed dial: dial/save/delete/list.", listOf("action" to "dial/save/delete/list", "label" to "Name/slot", "phone_number" to "Number"), listOf("action")))
put(t("google_maps", "Maps: search/food/navigate.", listOf("mode" to "search/food/navigate", "query" to "Place/food"), listOf("query")))
put(t("delete_file", "Delete file by name.", listOf("file_name" to "Name"), listOf("file_name")))
put(t("personal_reminder", "Timed call/message/task reminder.", listOf("action" to "add/list/cancel", "type" to "call/message/task", "target" to "Person/task", "message" to "Text", "datetime" to "YYYY-MM-DD HH:MM or HH:MM", "minutes_from_now" to "Minutes"), listOf("action"), mapOf("minutes_from_now" to "integer")))
put(t("set_display_timeout", "Screen awake 1/2/5/10 min.", listOf("minutes" to "1,2,5,10"), listOf("minutes"), mapOf("minutes" to "integer")))
put(t("linkedin_assistant", "LinkedIn open/notifs/messages/draft/post.", listOf("action" to "Action", "post_text" to "Text"), listOf("action")))
put(t("create_note", "Fix grammar & save note.", listOf("title" to "Title", "content" to "Text"), listOf("content")))
put(t("calculate_math", "Evaluate math.", listOf("expression" to "Expr"), listOf("expression")))
put(t("record_call", "Start/stop call recording.", listOf("start" to "true/false"), listOf("start"), mapOf("start" to "boolean")))
put(t("manage_email", "Gmail inbox/spam/search/write/draft/send.", listOf("action" to "Action", "query" to "Query", "to_email" to "To", "subject" to "Subj", "body" to "Body"), listOf("action")))
put(t("calendar_manage", "Calendar list/add/edit/delete.", listOf("action" to "Action", "title" to "Title", "start_datetime" to "YYYY-MM-DD HH:MM", "duration_mins" to "Mins", "location" to "Loc", "target_event" to "Target", "days_ahead" to "Days"), listOf("action"), mapOf("duration_mins" to "integer", "days_ahead" to "integer")))
put(t("adjust_brightness", "Brightness ±10%.", listOf("direction" to "increase/decrease", "percent" to "Step"), listOf("direction"), mapOf("percent" to "integer")))
put(t("adjust_volume", "Volume ±5.", listOf("direction" to "increase/decrease", "steps" to "Steps", "stream" to "media/ring/alarm/call"), listOf("direction"), mapOf("steps" to "integer")))
put(t("set_ringer_mode", "vibrate/silent/sound.", listOf("mode" to "Mode"), listOf("mode")))
put(t("bluetooth_control", "Bluetooth on/off/connect.", listOf("action" to "Action", "device_name" to "Device"), listOf("action")))
put(t("toggle_wifi", "Wi-Fi on/off.", listOf("turn_on" to "bool"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
put(t("toggle_dnd", "DND on/off.", listOf("turn_on" to "bool"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
put(t("lock_screen", "Lock screen.", emptyList(), emptyList()))
put(t("read_notifications", "Read notifications.", emptyList(), emptyList()))
put(t("whatsapp_call", "WhatsApp call.", listOf("contact_name" to "Name", "video_call" to "Video", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("video_call" to "boolean", "speakerphone" to "boolean")))
put(t("whatsapp_message", "WhatsApp message.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
put(t("whatsapp_view_status", "WhatsApp status.", listOf("contact_name" to "Name", "like_status" to "Like", "reply_text" to "Reply"), emptyList(), mapOf("like_status" to "boolean")))
put(t("save_contact", "Save contact.", listOf("name" to "Name", "phone_number" to "Num"), listOf("name", "phone_number")))
put(t("search_contacts", "Search contacts.", listOf("query" to "Name"), listOf("query")))
put(t("make_call", "SIM call.", listOf("contact_name" to "Name", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
put(t("send_sms", "Send SMS.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
put(t("dial_number", "Dial digits.", listOf("phone_number" to "Digits", "call_now" to "Call"), listOf("phone_number"), mapOf("call_now" to "boolean")))
put(t("toggle_airplane_mode", "Airplane mode.", listOf("turn_on" to "bool"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
put(t("toggle_hotspot", "Hotspot.", listOf("turn_on" to "bool"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
put(t("save_memory", "Remember fact.", listOf("key" to "Key", "value" to "Val"), listOf("key", "value")))
put(t("web_search", "Web search.", listOf("query" to "Query"), listOf("query")))
put(t("get_weather", "Weather.", listOf("city" to "City"), listOf("city")))
put(t("get_device_status", "Time/date/battery.", emptyList(), emptyList()))
put(t("set_alarm", "Alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
put(t("set_timer", "Timer seconds.", listOf("seconds" to "Sec", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
put(t("toggle_flashlight", "Torch on/off.", listOf("turn_on" to "bool"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
put(t("media_control", "play/pause/next/prev.", listOf("action" to "Action"), listOf("action")))
put(t("open_app", "Open app.", listOf("app_name" to "Name"), listOf("app_name")))
put(t("open_youtube", "YouTube search.", listOf("query" to "Query"), listOf("query")))
put(t("read_screen", "Read UI.", emptyList(), emptyList()))
put(t("tap_id", "Tap [id].", listOf("id" to "ID"), listOf("id"), mapOf("id" to "integer")))
put(t("tap_element", "Tap text.", listOf("text" to "Text"), listOf("text")))
put(t("tap_coordinates", "Tap %.", listOf("x_percent" to "X", "y_percent" to "Y", "long_press" to "Hold", "double_tap" to "Double"), listOf("x_percent", "y_percent"), mapOf("x_percent" to "number", "y_percent" to "number", "long_press" to "boolean", "double_tap" to "boolean")))
put(t("swipe_screen", "Swipe.", listOf("direction" to "Dir"), listOf("direction")))
put(t("type_text", "Type text.", listOf("text" to "Text", "field_hint" to "Hint", "submit" to "Enter"), listOf("text"), mapOf("submit" to "boolean")))
put(t("scroll_screen", "Scroll.", listOf("direction" to "Dir"), listOf("direction")))
put(t("press_navigation", "back/home/recents/notifications/quick_settings/screenshot.", listOf("action" to "Action"), listOf("action")))
}
}
}

