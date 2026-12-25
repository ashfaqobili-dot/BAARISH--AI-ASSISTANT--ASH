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
import kotlin.math.abs
import kotlin.math.roundToInt

object SystemTools {
private fun prefs(c: Context) = c.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
private fun go(c: Context, i: Intent) = ContactTools.safeStart(c, i)
private fun canCall(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
private fun sleep(ms: Long) { try { Thread.sleep(ms) } catch (_: Exception) {} }

fun setDisplayTimeout(c: Context, minutes: Int): String {
val m = listOf(1, 2, 5, 10).minByOrNull { abs(it - minutes) } ?: 2
prefs(c).edit().putInt("screen_timeout_mins", m).apply()
if (!Settings.System.canWrite(c)) {
go(c, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:${c.packageName}") })
return "Saved $m min awake. Allow 'Modify system settings'!"
}
return try { Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, m * 60_000); "Display awake: $m min." }
catch (e: Exception) { "Timeout error: ${e.message}" }
}

fun getSpeedDials(c: Context): JSONArray =
try { JSONArray(prefs(c).getString("speed_dials", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }

fun saveSpeedDial(c: Context, label: String, number: String): String {
val l = label.trim(); val n = number.replace(Regex("[^0-9+*#]"), "")
if (l.isEmpty() || n.isEmpty()) return "Provide name and number."
val arr = getSpeedDials(c); var upd = false
for (i in 0 until arr.length()) { val o = arr.optJSONObject(i) ?: continue; if (o.optString("label").equals(l, true)) { o.put("number", n); upd = true } }
if (!upd) arr.put(JSONObject().put("label", l).put("number", n))
prefs(c).edit().putString("speed_dials", arr.toString()).apply()
return "Saved speed dial '$l' ($n)."
}

fun deleteSpeedDial(c: Context, label: String): String {
val q = label.trim().lowercase(); val arr = getSpeedDials(c); val next = JSONArray(); var rem = false
for (i in 0 until arr.length()) { val o = arr.optJSONObject(i) ?: continue; if (o.optString("label").lowercase() == q) rem = true else next.put(o) }
prefs(c).edit().putString("speed_dials", next.toString()).apply()
return if (rem) "Deleted speed dial '$label'." else "Not found."
}

fun dialSpeedDial(c: Context, label: String): String {
val arr = getSpeedDials(c)
if (arr.length() == 0) return "No speed dials saved yet. Add them in Settings!"
val q = label.trim().lowercase()
var t: JSONObject? = if (q.isEmpty() && arr.length() == 1) arr.optJSONObject(0) else null
if (t == null && q.isNotEmpty()) for (i in 0 until arr.length()) {
val o = arr.optJSONObject(i) ?: continue
if (o.optString("label").lowercase().contains(q) || (i + 1).toString() == q) { t = o; break }
}
if (t == null) {
val s = (0 until arr.length()).mapNotNull { val o = arr.optJSONObject(it) ?: return@mapNotNull null; "${it + 1}. ${o.optString("label")}" }.joinToString(", ")
return "Which speed dial? Saved: $s"
}
val n = t.optString("number"); val l = t.optString("label")
go(c, Intent(if (canCall(c)) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$n")))
return "Speed dialing $l ($n)."
}

fun emergencyCall(c: Context, number: String, situation: String): String {
val d = number.replace(Regex("[^0-9]"), "")
if (d !in listOf("100", "108", "112")) return "EMERGENCY: Ask who to call — 100 (Police), 108 (Ambulance), or 112 (National Emergency) — and the situation."
go(c, Intent(if (canCall(c)) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$d")))
val lbl = when (d) { "100" -> "Police (100)"; "108" -> "Ambulance (108)"; else -> "Emergency (112)" }
return "Calling $lbl.${if (situation.isNotBlank()) " Situation: $situation." else ""} Stay safe!"
}

fun openGoogleMaps(c: Context, mode: String, query: String): String {
val q = query.trim().ifBlank { "best restaurants near me" }
val uri = when (mode.lowercase()) {
"navigate", "directions", "route" -> Uri.parse("google.navigation:q=${Uri.encode(q)}")
"food", "eat", "restaurant", "restaurants" -> Uri.parse("geo:0,0?q=${Uri.encode("best $q restaurants near me")}")
else -> Uri.parse("geo:0,0?q=${Uri.encode(q)}")
}
val mi = Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") }
go(c, if (c.packageManager.resolveActivity(mi, 0) != null) mi else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(q)}")))
return "Opened Google Maps for '$q'."
}

fun deleteFileByName(c: Context, fileName: String): String {
val q = fileName.trim().lowercase()
if (q.length < 2) return "Give exact filename to delete."
val dirs = listOfNotNull(c.filesDir, c.getExternalFilesDir(null), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS))
for (d in dirs) {
val m = d.listFiles()?.firstOrNull { it.isFile && it.name.lowercase().contains(q) } ?: continue
if (m.delete()) return "Deleted '${m.name}'."
go(c, Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" })
return "Android 16 protected '${m.name}'. Opened Files."
}
runCatching {
val cr = c.contentResolver; val u = MediaStore.Files.getContentUri("external")
cr.query(u, arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME), "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?", arrayOf("%$q%"), null)?.use { cur ->
if (cur.moveToFirst() && cr.delete(Uri.withAppendedPath(u, cur.getLong(0).toString()), null, null) > 0) return "Deleted '${cur.getString(1)}'."
}
}
go(c, Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" })
return "Opened Files app to delete '$fileName'."
}

fun adjustBrightness(c: Context, dir: String, step: Int = 10): String {
if (!Settings.System.canWrite(c)) { go(c, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:${c.packageName}") }); return "Allow 'Modify system settings'!" }
return try {
val cr = c.contentResolver; Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
val pct = ((Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f) * 100f).roundToInt()
val up = dir.lowercase() in listOf("up", "increase", "raise", "brighter", "high")
val np = (pct + if (up) step else -step).coerceIn(3, 100)
Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, ((np / 100f) * 255f).roundToInt().coerceIn(8, 255))
"Brightness: $np%."
} catch (e: Exception) { "Brightness error: ${e.message}" }
}

fun toggleWifi(c: Context, turnOn: Boolean): String {
val acc = BaarishAccessibilityService.instance
if (acc != null) {
acc.pressNav("quick_settings"); sleep(750)
val lbl = listOf("Wi-Fi", "Internet").firstOrNull { acc.readScreenSummary().contains(it, true) }
if (lbl != null && acc.tapByText(lbl)) { sleep(400); if (lbl == "Internet") acc.tapByText("Wi-Fi"); acc.pressNav("back"); return if (turnOn) "Wi-Fi on." else "Wi-Fi off." }
}
go(c, Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
return "Opened Wi-Fi settings."
}

fun toggleDnd(c: Context, turnOn: Boolean): String {
val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
if (!nm.isNotificationPolicyAccessGranted) { go(c, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return "Allow DND access first." }
nm.setInterruptionFilter(if (turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
return if (turnOn) "DND on." else "DND off."
}

fun lockScreen(): String {
val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control."
return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) "Locking screen." else "Failed."
}

fun readNotifications(): String {
val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control."
acc.pressNav("notifications"); sleep(750); val s = acc.readScreenSummary(); acc.pressNav("back"); return "NOTIFICATIONS:\n$s"
}

fun adjustVolume(c: Context, dir: String, steps: Int = 5, streamType: String = "media"): String {
val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
val s = when (streamType.lowercase()) { "ring", "ringer" -> AudioManager.STREAM_RING; "alarm" -> AudioManager.STREAM_ALARM; "call" -> AudioManager.STREAM_VOICE_CALL; else -> AudioManager.STREAM_MUSIC }
val up = dir.lowercase() in listOf("up", "increase", "raise", "high", "loud")
val max = am.getStreamMaxVolume(s); val t = (am.getStreamVolume(s) + if (up) steps else -steps).coerceIn(0, max)
return try { am.setStreamVolume(s, t, AudioManager.FLAG_SHOW_UI); "Volume: $t/$max." } catch (_: SecurityException) { "Allow DND access." }
}

fun setRingerMode(c: Context, mode: String): String {
val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager; val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager; val m = mode.lowercase()
if ((m.contains("silent") || m.contains("mute")) && !nm.isNotificationPolicyAccessGranted) { go(c, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return "Allow DND access." }
return try { when { m.contains("vibrate") -> { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE; "Vibrate mode." }; m.contains("silent") || m.contains("mute") -> { am.ringerMode = AudioManager.RINGER_MODE_SILENT; "Silent mode." }; else -> { am.ringerMode = AudioManager.RINGER_MODE_NORMAL; "Sound mode." } } }
catch (_: SecurityException) { "Allow DND access." }
}

@Suppress("DEPRECATION") private fun legacyBt(a: BluetoothAdapter): Boolean = a.enable()

fun bluetoothControl(c: Context, action: String, deviceName: String): String {
val ad = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return "No Bluetooth."
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ContextCompat.checkSelfPermission(c, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return "Bluetooth permission missing."
val acc = BaarishAccessibilityService.instance; val act = action.lowercase()
if (act == "off" || act == "disable") {
if (!ad.isEnabled) return "Bluetooth already off."
if (acc != null) { acc.pressNav("quick_settings"); sleep(650); if (acc.tapByText("Bluetooth")) { acc.pressNav("back"); return "Bluetooth off." } }
go(c, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return "Opened Bluetooth settings."
}
if (!ad.isEnabled && !runCatching { legacyBt(ad) }.getOrDefault(false)) {
if (acc != null) { acc.pressNav("quick_settings"); sleep(650); if (acc.tapByText("Bluetooth")) { sleep(700); acc.pressNav("back") } }
else { go(c, Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return "Tap Allow for Bluetooth." }
}
val paired = runCatching { ad.bondedDevices?.mapNotNull { it.name } ?: emptyList() }.getOrDefault(emptyList())
if (deviceName.isBlank()) return if (paired.isEmpty()) "Bluetooth on." else "Paired: ${paired.take(6).joinToString(", ")}."
if (acc == null) { go(c, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return "Enable Finger Control." }
go(c, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); sleep(1000)
if (acc.tapByText(deviceName)) return "Connecting to $deviceName."
acc.scrollScreen("down"); sleep(600)
return if (acc.tapByText(deviceName)) "Connecting to $deviceName." else "Opened Bluetooth settings."
}

fun toggleAirplaneMode(c: Context, turnOn: Boolean): String {
if ((Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0) == turnOn) return "Airplane mode already ${if (turnOn) "on" else "off"}."
val acc = BaarishAccessibilityService.instance ?: run { go(c, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); return "Opened Airplane Mode." }
acc.pressNav("quick_settings"); sleep(700)
val lbl = listOf("Airplane mode", "Aeroplane mode", "Flight mode").firstOrNull { acc.readScreenSummary().contains(it, true) }
if (lbl != null && acc.tapByText(lbl)) { acc.pressNav("back"); return if (turnOn) "Airplane on." else "Airplane off." }
go(c, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); return "Opened Airplane Mode."
}

fun toggleHotspot(c: Context, turnOn: Boolean): String {
val acc = BaarishAccessibilityService.instance ?: run { go(c, Intent("android.settings.TETHER_SETTINGS")); return "Opened Hotspot settings." }
acc.pressNav("quick_settings"); sleep(700)
if (acc.readScreenSummary().contains("hotspot", true) && acc.tapByText("Hotspot")) { acc.pressNav("back"); return if (turnOn) "Hotspot on." else "Hotspot off." }
go(c, Intent("android.settings.TETHER_SETTINGS")); return "Opened Hotspot settings."
}
}
