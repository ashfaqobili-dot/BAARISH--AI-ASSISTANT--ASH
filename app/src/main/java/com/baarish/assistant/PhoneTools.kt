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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhoneTools(private val context: Context) {

    private val mh = Handler(Looper.getMainLooper())
    private val memPrefs by lazy { context.getSharedPreferences("baarish_memory", Context.MODE_PRIVATE) }

    private fun safeStart(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mh.post {
            val l = BaarishAccessibilityService.instance ?: context
            try { l.startActivity(intent) } catch (_: Exception) { try { context.startActivity(intent) } catch (_: Exception) {} }
        }
    }

    fun getAllMemories(): String {
        val all = memPrefs.all
        return if (all.isEmpty()) "" else all.entries.joinToString("; ") { "${it.key}: ${it.value}" }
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
            put(t("save_memory", "Remember a personal fact permanently.", listOf("key" to "Label", "value" to "Fact"), listOf("key", "value")))
            put(t("dial_number", "Open dialing pad with number typed or call digits.", listOf("phone_number" to "Digits", "call_now" to "true to dial"), listOf("phone_number"), mapOf("call_now" to "boolean")))
            put(t("web_search", "Search live web for news, cricket, or facts.", listOf("query" to "Query"), listOf("query")))
            put(t("get_weather", "Get live weather for a city.", listOf("city" to "City"), listOf("city")))
            put(t("get_device_status", "Get current time, date, day, and battery.", emptyList(), emptyList()))
            put(t("set_alarm", "Set an alarm.", listOf("hour" to "0-23", "minute" to "0-59", "label" to "Label"), listOf("hour", "minute"), mapOf("hour" to "integer", "minute" to "integer")))
            put(t("set_timer", "Set a timer in seconds.", listOf("seconds" to "Seconds", "label" to "Label"), listOf("seconds"), mapOf("seconds" to "integer")))
            put(t("toggle_flashlight", "Turn torch on or off.", listOf("turn_on" to "true or false"), listOf("turn_on"), mapOf("turn_on" to "boolean")))
            put(t("media_control", "Music: play, pause, next, previous.", listOf("action" to "Action"), listOf("action")))
            put(t("open_app", "Open any app like WhatsApp, YouTube, Gmail, Chrome.", listOf("app_name" to "App name"), listOf("app_name")))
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
            put(t("make_call", "Call contact. speakerphone=true for loudspeaker.", listOf("contact_name" to "Name", "speakerphone" to "Speaker"), listOf("contact_name"), mapOf("speakerphone" to "boolean")))
            put(t("send_sms", "Send SMS to contact.", listOf("contact_name" to "Name", "message" to "Text"), listOf("contact_name", "message")))
            put(t("open_whatsapp", "Send WhatsApp message to contact.", listOf("contact_name" to "Name", "message" to "Text", "auto_send" to "Tap Send"), listOf("contact_name", "message"), mapOf("auto_send" to "boolean")))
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
                if (args.optBoolean("call_now", false) && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits"))); "Calling $digits now."
                } else { safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))); "Opened dialing pad with $digits." }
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
                safeStart(Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, h); putExtra(AlarmClock.EXTRA_MINUTES, m); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
                String.format(Locale.US, "Alarm set for %02d:%02d.", h, m)
            }
            "set_timer" -> {
                val sec = args.optInt("seconds", 60).coerceAtLeast(1)
                safeStart(Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, sec); putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("label", "Baarish")); putExtra(AlarmClock.EXTRA_SKIP_UI, true) })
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
            "open_app" -> launchApp(args.optString("app_name"))
            "open_youtube" -> {
                val q = args.optString("query")
                val yt = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")).apply { setPackage("com.google.android.youtube") }
                safeStart(if (context.packageManager.resolveActivity(yt, 0) != null) yt else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
                try { Thread.sleep(1000) } catch (_: Exception) {}; "Opened YouTube search for '$q'."
            }
            "compose_email" -> {
                safeStart(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(args.optString("to_email"))}?subject=${Uri.encode(args.optString("subject"))}&body=${Uri.encode(args.optString("body"))}")))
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
            "make_call", "send_sms", "open_whatsapp" -> contactTool(name, args)
            else -> "Unknown tool."
        }
    }

    fun tryDirectFallback(rawText: String): String? {
        val q = rawText.trim().lowercase().replace(" my ", " ").replace(" the ", " ")
        val rawDigits = rawText.replace(Regex("[^0-9]"), "")
        if ((q.contains("dial") || q.contains("pad") || q.contains("type")) && rawDigits.length >= 6) return execute("dial_number", JSONObject().put("phone_number", rawDigits).put("call_now", false), "", "")
        if (q.contains("flashlight") || q.contains("torch")) return execute("toggle_flashlight", JSONObject().put("turn_on", !q.contains("off")), "", "")
        if ((q.contains("time") || q.contains("battery") || q.contains("date")) && q.length < 45) return execute("get_device_status", JSONObject(), "", "")
        if (q.contains("weather") && q.contains(" in ")) { val city = q.substringAfter(" in ").trim(' ', '?', '.', '!').split(" ").take(2).joinToString(" "); if (city.isNotEmpty()) return NetTools.fetchWeather(city) }
        if (q.contains("youtube")) {
            val s = q.substringAfter("search ", "").ifEmpty { q.substringAfter("play ", "") }.replace("on youtube", "").trim()
            return if (s.isNotEmpty() && !s.contains("youtube")) execute("open_youtube", JSONObject().put("query", s), "", "") else launchApp("youtube")
        }
        if (q.startsWith("call ") || q.contains(" ko call")) {
            val spk = q.contains("speaker") || q.contains("loudspeaker")
            val name = q.replace("loudspeaker mein", "").replace("on speakerphone", "").replace("on speaker", "").replace("loudspeaker", "").replace("speaker", "").replace("ko call karo", "").replace("ko call", "").removePrefix("call ").replace("please", "").trim()
            if (name.isNotEmpty()) return contactTool("make_call", JSONObject().put("contact_name", name).put("speakerphone", spk))
        }
        if (q.contains("next song") || q.contains("next track")) return execute("media_control", JSONObject().put("action", "next"), "", "")
        if (q.contains("pause music") || q.contains("pause song")) return execute("media_control", JSONObject().put("action", "pause"), "", "")
        if (q.startsWith("open ") || q.startsWith("launch ")) return launchApp(q.removePrefix("open ").removePrefix("launch ").removeSuffix(" app").trim())
        return null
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

    private fun launchApp(query: String): String {
        val cleaned = query.trim().lowercase().removePrefix("my ").removePrefix("the ").removeSuffix(" app").trim()
        val q = when (cleaned) { "yt" -> "youtube"; "wa", "whats app" -> "whatsapp"; "mail", "mails", "email" -> "gmail"; "dialer", "dialing pad", "dialpad" -> "phone"; else -> cleaned }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q } ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) } ?: return "App '$query' not found."
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return "Cannot open ${match.loadLabel(pm)}."
        safeStart(launch); try { Thread.sleep(1000) } catch (_: Exception) {}
        return "Opened ${match.loadLabel(pm)}."
    }

    private fun contactTool(name: String, args: JSONObject): String {
        val rawInput = args.optString("contact_name").trim()
        val rawDigits = rawInput.replace(Regex("[^0-9+*#]"), "")
        if (name == "make_call" && rawDigits.length >= 7 && rawInput.none { it.isLetter() }) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "Call permission not granted."
            val spk = args.optBoolean("speakerphone", false)
            safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$rawDigits"))); if (spk) enableSpeakerAfterDial()
            return "Calling $rawDigits now."
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission not granted."
        val q = rawInput.lowercase()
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
                safeStart(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num"))); if (spk) enableSpeakerAfterDial()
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
                safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$d&text=${Uri.encode(msg)}")))
                val acc = BaarishAccessibilityService.instance
                if (acc != null &&
