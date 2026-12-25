package com.baarish.assistant

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

object SystemTools {

    fun setDisplayTimeout(context: Context, minutes: Int): String {
        val allowed = listOf(1, 2, 5, 10)
        val mins = if (minutes in allowed) minutes else allowed.minByOrNull { kotlin.math.abs(it - minutes) } ?: 2
        context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
            .edit().putInt("screen_timeout_mins", mins).apply()

        if (!Settings.System.canWrite(context)) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            })
            return "Saved $mins min awake preference. Allow 'Modify system settings' for Baarish to apply it phone-wide!"
        }
        return try {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, mins * 60_000)
            "Display awake timeout set to $mins minute${if (mins == 1) "" else "s"}."
        } catch (e: Exception) {
            "Could not set display timeout: ${e.message}"
        }
    }

    fun getSpeedDials(context: Context): JSONArray {
        val raw = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
            .getString("speed_dials", "[]") ?: "[]"
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    fun saveSpeedDial(context: Context, label: String, number: String): String {
        val cleanLabel = label.trim()
        val cleanNum = number.replace(Regex("[^0-9+*#]"), "")
        if (cleanLabel.isEmpty() || cleanNum.isEmpty()) return "Provide both a name and phone number."
        val arr = getSpeedDials(context)
        var updated = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("label").equals(cleanLabel, ignoreCase = true)) {
                o.put("number", cleanNum); updated = true
            }
        }
        if (!updated) arr.put(JSONObject().put("label", cleanLabel).put("number", cleanNum))
        context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
            .edit().putString("speed_dials", arr.toString()).apply()
        return "Saved speed dial '$cleanLabel' ($cleanNum)."
    }

    fun deleteSpeedDial(context: Context, label: String): String {
        val q = label.trim().lowercase()
        val arr = getSpeedDials(context)
        val next = JSONArray()
        var removed = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("label").lowercase() == q) removed = true else next.put(o)
        }
        context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
            .edit().putString("speed_dials", next.toString()).apply()
        return if (removed) "Deleted speed dial '$label'." else "Speed dial '$label' not found."
    }

    fun dialSpeedDial(context: Context, label: String): String {
        val arr = getSpeedDials(context)
        if (arr.length() == 0) return "No speed dial numbers saved yet. Add them in Settings -> Speed Dial!"
        val q = label.trim().lowercase()
        var target: JSONObject? = null
        if (q.isEmpty() && arr.length() == 1) {
            target = arr.optJSONObject(0)
        } else if (q.isNotEmpty()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("label").lowercase().contains(q) || (i + 1).toString() == q) {
                    target = o; break
                }
            }
        }
        if (target == null) {
            val list = (0 until arr.length()).mapNotNull {
                val o = arr.optJSONObject(it) ?: return@mapNotNull null
                "${it + 1}. ${o.optString("label")} (${o.optString("number")})"
            }.joinToString(", ")
            return "Which speed dial number should I call? Saved: $list"
        }
        val num = target.optString("number")
        val lbl = target.optString("label")
        return if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            ContactTools.safeStart(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$num")))
            "Speed dialing $lbl ($num)."
        } else {
            ContactTools.safeStart(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")))
            "Opened dialer for speed dial $lbl ($num)."
        }
    }

    fun emergencyCall(context: Context, number: String, situation: String): String {
        val digits = number.replace(Regex("[^0-9]"), "")
        if (digits !in listOf("100", "108", "112")) {
            return "EMERGENCY: Ask the user urgently who to call — 100 (Police), 108 (Ambulance), or 112 (National Emergency) — and ask what the situation is."
        }
        val label = when (digits) { "100" -> "Police (100)"; "108" -> "Ambulance (108)"; else -> "National Emergency (112)" }
        val intent = if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            Intent(Intent.ACTION_CALL, Uri.parse("tel:$digits"))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
        }
        ContactTools.safeStart(context, intent)
        val note = if (situation.isNotBlank()) " Situation noted: $situation." else ""
        return "Calling $label now.$note Stay safe!"
    }

    fun openGoogleMaps(context: Context, mode: String, query: String): String {
        val q = query.trim().ifBlank { "best restaurants near me" }
        val uri = when (mode.lowercase().trim()) {
            "navigate", "directions", "route" -> Uri.parse("google.navigation:q=${Uri.encode(q)}")
            "food", "eat", "restaurant", "restaurants" -> Uri.parse("geo:0,0?q=${Uri.encode(if (q.contains("food") || q.contains("restaurant") || q.contains("eat")) q else "best $q restaurants near me")}")
            else -> Uri.parse("geo:0,0?q=${Uri.encode(q)}")
        }
        val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") }
        if (context.packageManager.resolveActivity(mapsIntent, 0) != null) {
            ContactTools.safeStart(context, mapsIntent)
        } else {
            ContactTools.safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(q)}")))
        }
        return "Opened Google Maps for '$q'."
    }

    fun deleteFileByName(context: Context, fileName: String): String {
        val q = fileName.trim().lowercase()
        if (q.length < 2) return "Tell me the exact filename to delete."
        val dirs = listOfNotNull(
            context.filesDir,
            context.getExternalFilesDir(null),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        )
        for (d in dirs) {
            val match = d.listFiles()?.firstOrNull { it.isFile && it.name.lowercase().contains(q) }
            if (match != null) {
                return if (match.delete()) {
                    "Deleted file '${match.name}'."
                } else {
                    ContactTools.safeStart(context, Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                    })
                    "Android 16 protected '${match.name}'. I opened Files so you can confirm deleting it."
                }
            }
        }
        try {
            val cr = context.contentResolver
            val uri = MediaStore.Files.getContentUri("external")
            cr.query(uri, arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME),
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?", arrayOf("%$q%"), null)?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val disp = c.getString(1)
                    val itemUri = Uri.withAppendedPath(uri, id.toString())
                    val rows = cr.delete(itemUri, null, null)
                    if (rows > 0) return "Deleted '$disp'."
                }
            }
        } catch (_: Exception) {}
        ContactTools.safeStart(context, Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        })
        return "Could not directly delete '$fileName' (may be protected by Android 16 Scoped Storage). Opened Files app."
    }

    fun adjustBrightness(context: Context, direction: String, percentStep: Int = 10): String {
        if (!Settings.System.canWrite(context)) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            })
            return "Please allow 'Modify system settings' for Baarish so I can change screen brightness!"
        }
        return try {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            val curVal = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
            val curPct = ((curVal / 255f) * 100f).roundToInt()
            val up = direction.lowercase() in listOf("up", "increase", "raise", "brighter", "high")
            val newPct = (curPct + if (up) percentStep else -percentStep).coerceIn(3, 100)
            val newVal = ((newPct / 100f) * 255f).roundToInt().coerceIn(8, 255)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, newVal)
            if (up) "Increased brightness to $newPct%." else "Decreased brightness to $newPct%."
        } catch (e: Exception) {
            "Could not change brightness: ${e.message}"
        }
    }

    fun toggleWifi(context: Context, turnOn: Boolean): String {
        val acc = BaarishAccessibilityService.instance
        if (acc == null) {
            val act = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            ContactTools.safeStart(context, Intent(act))
            return "Opened Wi-Fi panel. Turn on Finger Control so I can tap it automatically!"
        }
        acc.pressNav("quick_settings")
        try { Thread.sleep(800) } catch (_: Exception) {}
        val scr = acc.readScreenSummary().lowercase()
        val label = listOf("Wi-Fi", "Internet").firstOrNull { scr.contains(it.lowercase()) }
        if (label != null && acc.tapByText(label)) {
            try { Thread.sleep(600) } catch (_: Exception) {}
            if (label == "Internet") { acc.tapByText("Wi-Fi"); try { Thread.sleep(400) } catch (_: Exception) {} }
            acc.pressNav("back")
            return if (turnOn) "Wi-Fi toggled on." else "Wi-Fi toggled off."
        }
        val act = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
        ContactTools.safeStart(context, Intent(act))
        return "Opened Wi-Fi settings."
    }

    fun toggleDnd(context: Context, turnOn: Boolean): String {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Allow 'Do Not Disturb access' for Baarish first."
        }
        nm.setInterruptionFilter(if (turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return if (turnOn) "Do Not Disturb turned on." else "Do Not Disturb turned off."
    }

    fun lockScreen(): String {
        val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control (Accessibility) to lock the screen by voice."
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) {
            "Locking screen."
        } else "Screen lock requires Android 9+ with Finger Control enabled."
    }

    fun readNotifications(): String {
        val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control (Accessibility) so I can read your notifications."
        acc.pressNav("notifications")
        try { Thread.sleep(850) } catch (_: Exception) {}
        val scr = acc.readScreenSummary()
        acc.pressNav("back")
        return "NOTIFICATIONS ON SCREEN:\n$scr"
    }

    fun adjustVolume(context: Context, direction: String, steps: Int = 5, streamType: String = "media"): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = when (streamType.lowercase()) {
            "ring", "ringer" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "call" -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.STREAM_MUSIC
        }
        val up = direction.lowercase() in listOf("up", "increase", "raise", "high", "loud")
        val cur = am.getStreamVolume(stream); val max = am.getStreamMaxVolume(stream)
        val target = (cur + if (up) steps else -steps).coerceIn(0, max)
        return try {
            am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
            if (up) "Increased volume to $target out of $max." else "Decreased volume to $target out of $max."
        } catch (_: SecurityException) {
            "Allow Do Not Disturb access in Settings to change ringer volume."
        }
    }

    fun setRingerMode(context: Context, mode: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val m = mode.lowercase().trim()
        if ((m.contains("silent") || m.contains("mute")) && !nm.isNotificationPolicyAccessGranted) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Please allow 'Do Not Disturb access' for Baarish for Silent mode."
        }
        return try {
            when {
                m.contains("vibrate") -> { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "Phone set to Vibrate mode." }
                m.contains("silent") || m.contains("mute") -> { am.ringerMode = AudioManager.RINGER_MODE_SILENT; "Phone set to Silent mode." }
                else -> { am.ringerMode = AudioManager.RINGER_MODE_NORMAL; "Phone set to Sound mode." }
            }
        } catch (_: SecurityException) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            "Allow Do Not Disturb access for Baarish to switch sound modes."
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyEnableBt(adapter: BluetoothAdapter): Boolean = adapter.enable()

    private fun hasBtPerm(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun bluetoothControl(context: Context, action: String, deviceName: String): String {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return "Bluetooth not available."
        if (!hasBtPerm(context)) return "Bluetooth permission not granted."
        val act = action.lowercase().trim()
        val acc = BaarishAccessibilityService.instance

        if (act == "off" || act == "disable") {
            if (!adapter.isEnabled) return "Bluetooth is already off."
            if (acc != null) {
                acc.pressNav("quick_settings"); try { Thread.sleep(750) } catch (_: Exception) {}
                if (acc.tapByText("Bluetooth")) { try { Thread.sleep(350) } catch (_: Exception) {}; acc.pressNav("back"); return "Bluetooth turned off." }
            }
            ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return "Opened Bluetooth settings to turn it off."
        }

        if (!adapter.isEnabled) {
            var turnedOn = false
            try { turnedOn = legacyEnableBt(adapter) } catch (_: Exception) {}
            if (!turnedOn) {
                if (acc != null) {
                    acc.pressNav("quick_settings"); try { Thread.sleep(800) } catch (_: Exception) {}
                    if (acc.tapByText("Bluetooth")) { try { Thread.sleep(1000) } catch (_: Exception) {}; acc.pressNav("back") }
                    else { ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); try { Thread.sleep(1000) } catch (_: Exception) {}; acc.tapByText("Bluetooth") }
                } else {
                    ContactTools.safeStart(context, Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return "Tap Allow to turn on Bluetooth."
                }
            } else { try { Thread.sleep(1000) } catch (_: Exception) {} }
        }

        val paired = try { adapter.bondedDevices?.mapNotNull { it.name } ?: emptyList() } catch (_: Exception) { emptyList() }
        if (deviceName.isBlank()) {
            return if (paired.isEmpty()) "Bluetooth is on, no paired devices found."
            else "Bluetooth is on. Paired devices: ${paired.take(6).joinToString(", ")}. Ask which device to connect."
        }

        val q = deviceName.trim().lowercase()
        val target = paired.firstOrNull { it.lowercase() == q } ?: paired.firstOrNull { it.lowercase().contains(q) } ?: deviceName.trim()
        if (acc == null) { ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return "Enable Finger Control so I can tap $target!" }
        ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        try { Thread.sleep(1200) } catch (_: Exception) {}
        if (acc.tapByText(target)) return "Connecting to $target."
        if (acc.tapByText("See all")) { try { Thread.sleep(900) } catch (_: Exception) {}; if (acc.tapByText(target)) return "Connecting to $target." }
        acc.scrollScreen("down"); try { Thread.sleep(700) } catch (_: Exception) {}
        if (acc.tapByText(target)) return "Connecting to $target."
        return "Opened Bluetooth settings—could not see '$target'."
    }

    fun toggleAirplaneMode(context: Context, turnOn: Boolean): String {
        val isOn = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        if (isOn == turnOn) return "Airplane mode is already ${if (turnOn) "on" else "off"}."
        val acc = BaarishAccessibilityService.instance ?: run { ContactTools.safeStart(context, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); return "Opened Airplane Mode settings." }
        acc.pressNav("quick_settings"); try { Thread.sleep(800) } catch (_: Exception) {}
        val qs = acc.readScreenSummary().lowercase()
        val lbl = listOf("Airplane mode", "Aeroplane mode", "Flight mode").firstOrNull { qs.contains(it.lowercase()) }
