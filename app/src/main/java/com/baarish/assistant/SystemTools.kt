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
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

object SystemTools {

    fun setPhoneScreenTimeout(context: Context, minutes: Int): String {
        if (!Settings.System.canWrite(context)) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:${context.packageName}") })
            return "Please allow 'Modify system settings' for Baarish so I can change phone screen timeout!"
        }
        val ms = (minutes.coerceIn(1, 30) * 60000)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
        return "Phone display sleep timer set to $minutes minute(s)."
    }

    fun mapsSearch(context: Context, query: String, navigate: Boolean): String {
        val uri = if (navigate) Uri.parse("google.navigation:q=${Uri.encode(query)}") else Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") }
        if (context.packageManager.resolveActivity(mapsIntent, 0) != null) ContactTools.safeStart(context, mapsIntent)
        else ContactTools.safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}")))
        return if (navigate) "Starting Google Maps navigation to $query." else "Opened Google Maps for $query."
    }

    fun deleteFileByName(context: Context, fileName: String): String {
        val q = fileName.trim().lowercase()
        if (q.isEmpty()) return "Tell me the exact filename to delete."
        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.listFiles()?.firstOrNull { it.name.lowercase().contains(q) }?.let { f ->
            if (f.delete()) return "Deleted ${f.name}."
        }
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.listFiles()?.firstOrNull { it.name.lowercase().contains(q) }?.let { f ->
            if (f.delete()) return "Deleted ${f.name} from Downloads."
        }
        val acc = BaarishAccessibilityService.instance
        val launched = ContactTools.launchApp(context, "files")
        if (acc == null || launched.contains("not found")) return "Opened Files. Delete '$fileName' manually due to Android file protection."
        try { Thread.sleep(1000) } catch (_: Exception) {}
        if (acc.tapByText("Search")) {
            try { Thread.sleep(500) } catch (_: Exception) {}
            acc.typeText(fileName, null, true); try { Thread.sleep(900) } catch (_: Exception) {}
        }
        return "Searched '$fileName' in Files so you can confirm and delete it safely."
    }

    fun adjustBrightness(context: Context, direction: String, percentStep: Int = 10): String {
        if (!Settings.System.canWrite(context)) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:${context.packageName}") })
            return "Please allow 'Modify system settings' for Baarish so I can change screen brightness!"
        }
        return try {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            val curPct = ((Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f) * 100f).roundToInt()
            val up = direction.lowercase() in listOf("up", "increase", "raise", "brighter", "high")
            val newPct = (curPct + if (up) percentStep else -percentStep).coerceIn(3, 100)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, ((newPct / 100f) * 255f).roundToInt().coerceIn(8, 255))
            if (up) "Increased brightness to $newPct%." else "Decreased brightness to $newPct%."
        } catch (e: Exception) { "Could not change brightness: ${e.message}" }
    }

    fun wifiControl(context: Context, action: String, networkName: String, password: String): String {
        val acc = BaarishAccessibilityService.instance
        if (acc == null) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_WIFI_SETTINGS))
            return "Opened Wi-Fi settings. Enable Finger Control in Settings so I can tap and connect automatically!"
        }
        val act = action.lowercase().trim()
        ContactTools.safeStart(context, Intent(Settings.ACTION_WIFI_SETTINGS))
        try { Thread.sleep(1100) } catch (_: Exception) {}

        val scr1 = acc.readScreenSummary()
        val swLine = scr1.lines().firstOrNull {
            (it.contains("wi-fi", true) || it.contains("wlan", true)) && (it.contains("[ON]") || it.contains("[OFF]"))
        } ?: scr1.lines().firstOrNull { it.contains("[ON]") || it.contains("[OFF]") }
        val swId = swLine?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
        val isOn = swLine?.contains("[ON]") == true

        if (act == "off" || act == "disable") {
            if (!isOn) return "Wi-Fi is already off."
            if (swId != null && acc.tapById(swId)) return "Wi-Fi turned off."
            return "Opened Wi-Fi settings to turn it off."
        }

        if (!isOn && swId != null) {
            acc.tapById(swId)
            try { Thread.sleep(2200) } catch (_: Exception) {}
        }

        val net = networkName.trim()
        if (net.isBlank()) {
            val scr2 = acc.readScreenSummary()
            return "Wi-Fi is on. SCREEN NETWORKS:\n$scr2"
        }

        var tapped = acc.tapByText(net)
        if (!tapped) {
            acc.scrollScreen("down")
            try { Thread.sleep(700) } catch (_: Exception) {}
            tapped = acc.tapByText(net)
        }
        if (!tapped) return "Wi-Fi is on, could not see '$net' on screen right now. SCREEN:\n${acc.readScreenSummary()}"

        if (password.isNotBlank()) {
            try { Thread.sleep(900) } catch (_: Exception) {}
            var typed = acc.typeText(password, null, false)
            if (!typed) {
                if (acc.tapByText("Password") || acc.tapByText("Enter password")) {
                    try { Thread.sleep(300) } catch (_: Exception) {}
                }
                typed = acc.typeText(password, "Password", false) || acc.typeText(password, null, false)
            }
            if (!typed) return "Tapped '$net', but could not find the password box. SCREEN:\n${acc.readScreenSummary()}"
            try { Thread.sleep(450) } catch (_: Exception) {}
            val clicked = listOf("Connect", "Join", "Save", "OK").any { acc.tapByText(it) }
            return if (clicked) "Connecting Wi-Fi to $net." else "Typed password for $net. SCREEN:\n${acc.readScreenSummary()}"
        }

        try { Thread.sleep(700) } catch (_: Exception) {}
        return "Tapped '$net'. SCREEN:\n${acc.readScreenSummary()}"
    }

    fun toggleDnd(context: Context, turnOn: Boolean): String {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) { ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return "Allow 'Do Not Disturb access' first." }
        nm.setInterruptionFilter(if (turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
        return if (turnOn) "Do Not Disturb on." else "Do Not Disturb off."
    }

    fun lockScreen(): String {
        val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to lock screen."
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) "Locking screen." else "Lock requires Android 9+."
    }

    fun readNotifications(): String {
        val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to read notifications."
        acc.pressNav("notifications"); try { Thread.sleep(850) } catch (_: Exception) {}
        val scr = acc.readScreenSummary(); acc.pressNav("back"); return "NOTIFICATIONS:\n$scr"
    }

    fun adjustVolume(context: Context, direction: String, steps: Int = 5, streamType: String = "media"): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = when (streamType.lowercase()) { "ring", "ringer" -> AudioManager.STREAM_RING; "alarm" -> AudioManager.STREAM_ALARM; "call" -> AudioManager.STREAM_VOICE_CALL; else -> AudioManager.STREAM_MUSIC }
        val up = direction.lowercase() in listOf("up", "increase", "raise", "high", "loud")
        val cur = am.getStreamVolume(stream); val max = am.getStreamMaxVolume(stream)
        val target = (cur + if (up) steps else -steps).coerceIn(0, max)
        return try { am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI); "Volume: $target/$max." }
        catch (_: SecurityException) { "Allow Do Not Disturb access for ringer volume." }
    }

    fun setRingerMode(context: Context, mode: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val m = mode.lowercase().trim()
        if ((m.contains("silent") || m.contains("mute")) && !nm.isNotificationPolicyAccessGranted) { ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return "Allow DND access for Silent mode." }
        return try {
            when { m.contains("vibrate") -> { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "Vibrate mode." }; m.contains("silent") || m.contains("mute") -> { am.ringerMode = AudioManager.RINGER_MODE_SILENT; "Silent mode." }; else -> { am.ringerMode = AudioManager.RINGER_MODE_NORMAL; "Sound mode." } }
        } catch (_: SecurityException) { ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); "Allow DND access." }
    }

    @Suppress("DEPRECATION") private fun legacyEnableBt(a: BluetoothAdapter): Boolean = a.enable()
    private fun hasBtPerm(c: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || ContextCompat.checkSelfPermission(c, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun bluetoothControl(context: Context, action: String, deviceName: String): String {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return "Bluetooth unavailable."
        if (!hasBtPerm(context)) return "Bluetooth permission missing."
        val act = action.lowercase().trim(); val acc = BaarishAccessibilityService.instance
        if (act == "off" || act == "disable") {
            if (!adapter.isEnabled) return "Bluetooth already off."
            if (acc != null) { acc.pressNav("quick_settings"); try { Thread.sleep(750) } catch (_: Exception) {}; if (acc.tapByText("Bluetooth")) { try { Thread.sleep(350) } catch (_: Exception) {}; acc.pressNav("back"); return "Bluetooth off." } }
            ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return "Opened Bluetooth settings."
        }
        if (!adapter.isEnabled) {
            var ok = false; try { ok = legacyEnableBt(adapter) } catch (_: Exception) {}
            if (!ok && acc != null) { acc.pressNav("quick_settings"); try { Thread.sleep(800) } catch (_: Exception) {}; if (acc.tapByText("Bluetooth")) { try { Thread.sleep(1000) } catch (_: Exception) {}; acc.pressNav("back") } }
            else if (!ok) { ContactTools.safeStart(context, Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return "Tap Allow to turn on Bluetooth." }
            else try { Thread.sleep(1000) } catch (_: Exception) {}
        }
        val paired = try { adapter.bondedDevices?.mapNotNull { it.name } ?: emptyList() } catch (_: Exception) { emptyList() }
        if (deviceName.isBlank()) return if (paired.isEmpty()) "Bluetooth is on, no paired devices found." else "Bluetooth is on. Paired devices: ${paired.take(6).joinToString(", ")}. Ask which device to connect."
        val q = deviceName.trim().lowercase(); val target = paired.firstOrNull { it.lowercase() == q } ?: paired.firstOrNull { it.lowercase().contains(q) } ?: deviceName.trim()
        if (acc == null) { ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return "Enable Finger Control to tap $target!" }
        ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); try { Thread.sleep(1200) } catch (_: Exception) {}
        if (acc.tapByText(target)) return "Connecting to $target."
        if (acc.tapByText("See all")) { try { Thread.sleep(900) } catch (_: Exception) {}; if (acc.tapByText(target)) return "Connecting to $target." }
        acc.scrollScreen("down"); try { Thread.sleep(700) } catch (_: Exception) {}
        return if (acc.tapByText(target)) "Connecting to $target." else "Opened Bluetooth settings—could not see '$target'."
    }

    fun toggleAirplaneMode(context: Context, turnOn: Boolean): String {
        val isOn = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        if (isOn == turnOn) return "Airplane mode already ${if (turnOn) "on" else "off"}."
        val acc = BaarishAccessibilityService.instance ?: run { ContactTools.safeStart(context, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); return "Opened Airplane Mode settings." }
        acc.pressNav("quick_settings"); try { Thread.sleep(800) } catch (_: Exception) {}
        val qs = acc.readScreenSummary().lowercase()
        val lbl = listOf("Airplane mode", "Aeroplane mode", "Flight mode").firstOrNull { qs.contains(it.lowercase()) }
        if (lbl != null && acc.tapByText(lbl)) { try { Thread.sleep(450) } catch (_: Exception) {}; acc.pressNav("back"); return if (turnOn) "Airplane mode on." else "Airplane mode off." }
        ContactTools.safeStart(context, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); try { Thread.sleep(1000) } catch (_: Exception) {}
        val row = acc.readScreenSummary().lines().firstOrNull { (it.contains("airplane", true) || it.contains("aeroplane", true) || it.contains("flight", true)) && (it.contains("[ON]") || it.contains("[OFF]")) }
        val id = row?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
        if (id != null && acc.tapById(id)) return if (turnOn) "Airplane mode on." else "Airplane mode off."
        return "Opened Airplane Mode settings."
    }

    fun toggleHotspot(context: Context, turnOn: Boolean): String {
        val acc = BaarishAccessibilityService.instance ?: run { ContactTools.safeStart(context, Intent("android.settings.TETHER_SETTINGS")); return "Opened Hotspot settings." }
        acc.pressNav("quick_settings"); try { Thread.sleep(800) } catch (_: Exception) {}
        if (acc.readScreenSummary().lowercase().contains("hotspot") && acc.tapByText("Hotspot")) { try { Thread.sleep(400) } catch (_: Exception) {}; acc.pressNav("back"); return if (turnOn) "Hotspot on." else "Hotspot off." }
        ContactTools.safeStart(context, Intent("android.settings.TETHER_SETTINGS")); try { Thread.sleep(1000) } catch (_: Exception) {}
        val scr = acc.readScreenSummary().lowercase()
        if (scr.contains("wi-fi hotspot")) acc.tapByText("Wi-Fi hotspot") else if (scr.contains("personal hotspot")) acc.tapByText("Personal hotspot") else if (scr.contains("portable hotspot")) acc.tapByText("Portable hotspot")
        try { Thread.sleep(700) } catch (_: Exception) {}
        val sw = acc.readScreenSummary().lines().firstOrNull { it.contains("[ON]") || it.contains("[OFF]") }
        val id = sw?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
        if (id != null) {
            val isOn = sw.contains("[ON]")
            if ((turnOn && !isOn) || (!turnOn && isOn)) { acc.tapById(id); return if (turnOn) "Hotspot on." else "Hotspot off." }
            return if (turnOn) "Hotspot already on." else "Hotspot already off."
        }
        return "Opened Hotspot settings."
    }
}
