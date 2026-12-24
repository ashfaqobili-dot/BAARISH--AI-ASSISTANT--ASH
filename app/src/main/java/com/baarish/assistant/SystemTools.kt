package com.baarish.assistant

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

object SystemTools {

    fun adjustVolume(context: Context, direction: String, steps: Int = 5, streamType: String = "media"): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = when (streamType.lowercase()) {
            "ring", "ringer" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "call" -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.STREAM_MUSIC
        }
        val up = direction.lowercase() in listOf("up", "increase", "raise", "high", "loud")
        val cur = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream)
        val target = (cur + if (up) steps else -steps).coerceIn(0, max)
        return try {
            am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
            if (up) "Increased volume to $target out of $max." else "Decreased volume to $target out of $max."
        } catch (_: SecurityException) {
            "Could not change ringer volume. Allow Do Not Disturb access in Settings -> Lock-Screen, Battery & SMS."
        }
    }

    fun setRingerMode(context: Context, mode: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val m = mode.lowercase().trim()
        if ((m.contains("silent") || m.contains("mute")) && !nm.isNotificationPolicyAccessGranted) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Please allow 'Do Not Disturb access' for Baarish so I can put your phone on Silent mode."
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
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            ?: return "Bluetooth is not available on this phone."
        if (!hasBtPerm(context)) return "Bluetooth permission is not granted. Tap Settings -> Lock-Screen, Battery & SMS."

        val act = action.lowercase().trim()
        val acc = BaarishAccessibilityService.instance

        if (act == "off" || act == "disable") {
            if (!adapter.isEnabled) return "Bluetooth is already off."
            if (acc != null) {
                acc.pressNav("quick_settings")
                try { Thread.sleep(750) } catch (_: Exception) {}
                if (acc.tapByText("Bluetooth")) { try { Thread.sleep(350) } catch (_: Exception) {}; acc.pressNav("back"); return "Bluetooth turned off." }
            }
            ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return "Opened Bluetooth settings to turn it off."
        }

        // Turn ON Bluetooth if currently off
        if (!adapter.isEnabled) {
            var turnedOn = false
            try { turnedOn = legacyEnableBt(adapter) } catch (_: Exception) {}
            if (!turnedOn) {
                if (acc != null) {
                    acc.pressNav("quick_settings")
                    try { Thread.sleep(800) } catch (_: Exception) {}
                    if (acc.tapByText("Bluetooth")) {
                        try { Thread.sleep(1000) } catch (_: Exception) {}
                        acc.pressNav("back")
                    } else {
                        ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        try { Thread.sleep(1000) } catch (_: Exception) {}
                        acc.tapByText("Bluetooth")
                    }
                } else {
                    ContactTools.safeStart(context, Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    return "Please tap Allow to turn on Bluetooth."
                }
            } else {
                try { Thread.sleep(1000) } catch (_: Exception) {}
            }
        }

        val paired = try { adapter.bondedDevices?.mapNotNull { it.name } ?: emptyList() } catch (_: Exception) { emptyList() }
        if (deviceName.isBlank()) {
            return if (paired.isEmpty()) "Bluetooth is on, no paired devices found yet."
            else "Bluetooth is on. Paired devices: ${paired.take(6).joinToString(", ")}. Ask which device to connect."
        }

        val q = deviceName.trim().lowercase()
        val target = paired.firstOrNull { it.lowercase() == q } ?: paired.firstOrNull { it.lowercase().contains(q) } ?: deviceName.trim()
        if (acc == null) {
            ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return "Enable Finger Control in Settings so I can tap $target automatically!"
        }

        ContactTools.safeStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        try { Thread.sleep(1200) } catch (_: Exception) {}
        if (acc.tapByText(target)) return "Connecting to $target."
        if (acc.tapByText("See all")) {
            try { Thread.sleep(900) } catch (_: Exception) {}
            if (acc.tapByText(target)) return "Connecting to $target."
        }
        acc.scrollScreen("down")
        try { Thread.sleep(700) } catch (_: Exception) {}
        if (acc.tapByText(target)) return "Connecting to $target."
        return "Opened Bluetooth settings—could not see '$target' on screen."
    }

    fun toggleAirplaneMode(context: Context, turnOn: Boolean): String {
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

    fun toggleHotspot(context: Context, turnOn: Boolean): String {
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
}
