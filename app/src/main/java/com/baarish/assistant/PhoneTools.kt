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
fun buildToolSpecs(openAi: Boolean): JSONArray = ToolSpecs.build(openAi)

fun execute(name: String, args: JSONObject, provider: String, apiKey: String): String {
brain.recordHabit(name); val acc = BaarishAccessibilityService.instance
return when (name) {
"emergency_call" -> SystemTools.emergencyCall(context, args.optString("number"), args.optString("situation"))
"speed_dial" -> when (args.optString("action", "dial").lowercase()) {
"save", "add" -> SystemTools.saveSpeedDial(context, args.optString("label"), args.optString("phone_number"))
"delete", "remove" -> SystemTools.deleteSpeedDial(context, args.optString("label"))
"list" -> { val a = SystemTools.getSpeedDials(context); if (a.length() == 0) "No speed dials." else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> "${it + 1}. ${o.optString("label")}: ${o.optString("number")}" } }.joinToString("\n") }
else -> SystemTools.dialSpeedDial(context, args.optString("label"))
}
"google_maps" -> SystemTools.openGoogleMaps(context, args.optString("mode", "search"), args.optString("query"))
"delete_file" -> SystemTools.deleteFileByName(context, args.optString("file_name"))
"personal_reminder" -> when (args.optString("action", "add").lowercase()) {
"list" -> ReminderHelper.listPending(context)
"cancel", "delete" -> ReminderHelper.cancelReminder(context, args.optString("target").ifBlank { args.optString("message") })
else -> ReminderHelper.parseAndSchedule(context, args.optString("type", "task"), args.optString("target"), args.optString("message"), args.optString("datetime"), args.optInt("minutes_from_now", 0))
}
"set_display_timeout" -> SystemTools.setDisplayTimeout(context, args.optInt("minutes", 2))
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
"bluetooth_control" -> SystemTools.bluetoothControl(context, args.optString("action", "on"), args.optString("device_name"))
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
val d = args.optString("phone_number").replace(Regex("[^0-9+*#]"), ""); if (d.isEmpty()) return "Invalid number."
val call = args.optBoolean("call_now", false) && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
ContactTools.safeStart(context, Intent(if (call) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$d")))
if (call) "Calling $d." else "Opened dialer with $d."
}
"web_search" -> NetTools.webSearch(args.optString("query"), provider, apiKey)
"get_weather" -> NetTools.fetchWeather(args.optString("city"))
"get_device_status" -> {
val now = SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
"Time: $now. Battery: ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (bm.isCharging) " (charging)" else ""}."
}
"set_alarm" -> {
val h = args.optInt("hour", 7).coerceIn(0, 23); val m = args.optInt("minute", 0).coerceIn(0, 59)
ContactTools.safeStart(context, Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, h); putExtra(AlarmClock.EXTRA_MINUTES, m); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
String.format(Locale.US, "Alarm set %02d:%02d.", h, m)
}
"set_timer" -> {
val s = args.optInt("seconds", 60).coerceAtLeast(1)
ContactTools.safeStart(context, Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, s); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
"Timer set for $s sec."
}
"toggle_flashlight" -> {
val on = args.optBoolean("turn_on", true)
runCatching { val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager; val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return "No torch."; cm.setTorchMode(id, on); if (on) "Torch on." else "Torch off." }.getOrDefault("Torch error.")
}
"media_control" -> {
val code = when (args.optString("action").lowercase()) { "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE }
val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager; am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)); "Done."
}
"open_app" -> ContactTools.launchApp(context, args.optString("app_name"))
"open_youtube" -> { val q = args.optString("query"); val u = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}"); val yt = Intent(Intent.ACTION_VIEW, u).apply { setPackage("com.google.android.youtube") }; ContactTools.safeStart(context, if (context.packageManager.resolveActivity(yt, 0) != null) yt else Intent(Intent.ACTION_VIEW, u)); "Opened YouTube for '$q'." }
"read_screen" -> acc?.readScreenSummary() ?: "Screen Control OFF."
"tap_id" -> if (acc?.tapById(args.optInt("id", -1)) == true) "Tapped." else "Not found."
"tap_element" -> if (acc?.tapByText(args.optString("text")) == true) "Tapped." else "Not found."
"tap_coordinates" -> if (acc?.tapPercent(args.optDouble("x_percent", 50.0).toFloat(), args.optDouble("y_percent", 50.0).toFloat(), args.optBoolean("long_press", false), args.optBoolean("double_tap", false)) == true) "Done." else "Failed."
"swipe_screen" -> if (acc?.swipeGesture(args.optString("direction", "up")) == true) "Swiped." else "Failed."
"type_text" -> if (acc?.typeText(args.optString("text"), args.optString("field_hint"), args.optBoolean("submit", false)) == true) "Typed." else "No box."
"scroll_screen" -> if (acc?.scrollScreen(args.optString("direction", "down")) == true) "Scrolled." else "Failed."
"press_navigation" -> { if (acc == null) return "Screen Control OFF."; acc.pressNav(args.optString("action", "back")); "Done." }
"make_call", "send_sms" -> ContactTools.contactTool(context, name, args)
else -> "Unknown tool."
}
}

fun tryDirectFallback(rawText: String): String? {
val q = rawText.trim().lowercase().replace(" my ", " ").replace(" the ", " ").replace("linkdin", "linkedin")
val d = rawText.replace(Regex("[^0-9]"), "")
if (q == "emergency" || q.startsWith("emergency")) {
val c = listOf("100", "108", "112").firstOrNull { q.contains(it) } ?: when { q.contains("police") -> "100"; q.contains("ambulance") || q.contains("hospital") -> "108"; else -> "" }
return if (c.isNotEmpty()) SystemTools.emergencyCall(context, c, rawText) else "Emergency! Who should I call — 100 (Police), 108 (Ambulance), or 112 (National Emergency)? And what is the situation?"
}
if (q.contains("speed dial")) return SystemTools.dialSpeedDial(context, q.substringAfter("speed dial").replace("call", "").trim())
if (q.contains("display") && (q.contains("min") || q.contains("awake") || q.contains("timeout"))) return SystemTools.setDisplayTimeout(context, listOf(10, 5, 2, 1).firstOrNull { q.contains("$it") } ?: 2)
if (q.contains("brightness")) return SystemTools.adjustBrightness(context, if (q.contains("decrease") || q.contains("down")) "decrease" else "increase", 10)
if (q.contains("volume")) return SystemTools.adjustVolume(context, if (q.contains("decrease") || q.contains("down")) "decrease" else "increase", 5)
if (q.contains("airplane") || q.contains("aeroplane") || q.contains("flight mode")) return SystemTools.toggleAirplaneMode(context, !q.contains("off"))
if (q.contains("hotspot")) return SystemTools.toggleHotspot(context, !q.contains("off"))
if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !q.contains("off")), "", "")
if ((q.contains("dial") || q.contains("pad")) && d.length >= 6) return execute("dial_number", JSONObject().put("phone_number", d).put("call_now", false), "", "")
if ((q.startsWith("open ") || q.startsWith("launch ")) && !q.contains(" and ") && q.split(" ").size <= 3) return ContactTools.launchApp(context, q.removePrefix("open ").removePrefix("launch ").removeSuffix(" app").trim())
return null
}
}

