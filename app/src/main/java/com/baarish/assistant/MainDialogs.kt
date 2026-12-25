package com.baarish.assistant
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.webkit.JavascriptInterface
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject

object MainDialogs {
fun showSpeedDial(a: Activity) {
val arr = SystemTools.getSpeedDials(a)
val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> "${it + 1}. ${o.optString("label")} — ${o.optString("number")}" } }.toTypedArray()
AlertDialog.Builder(a).setTitle("Speed Dial Numbers")
.setItems(if (items.isNotEmpty()) items else arrayOf("No numbers saved yet")) { _, idx ->
if (idx in 0 until arr.length()) {
val o = arr.optJSONObject(idx) ?: return@setItems; val lbl = o.optString("label")
AlertDialog.Builder(a).setTitle(lbl).setMessage(o.optString("number"))
.setPositiveButton("Call Now") { _, _ -> SystemTools.dialSpeedDial(a, lbl) }
.setNegativeButton("Delete") { _, _ -> Toast.makeText(a, SystemTools.deleteSpeedDial(a, lbl), Toast.LENGTH_SHORT).show() }
.setNeutralButton("Close", null).show()
}
}
.setPositiveButton("+ Add New") { _, _ -> showAddSpeedDial(a) }
.setNegativeButton("Close", null).show()
}

private fun showAddSpeedDial(a: Activity) {
val lay = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 8) }
val etN = EditText(a).apply { hint = "Name (e.g. Mom, Dad)" }
val etP = EditText(a).apply { hint = "Phone number"; inputType = InputType.TYPE_CLASS_PHONE }
lay.addView(etN); lay.addView(etP)
AlertDialog.Builder(a).setTitle("Add Speed Dial").setView(lay)
.setPositiveButton("Save") { _, _ -> Toast.makeText(a, SystemTools.saveSpeedDial(a, etN.text.toString(), etP.text.toString()), Toast.LENGTH_SHORT).show() }
.setNegativeButton("Cancel", null).show()
}

fun showTimeout(a: Activity) {
val opts = arrayOf("1 minute", "2 minutes", "5 minutes", "10 minutes")
val vals = intArrayOf(1, 2, 5, 10)
val cur = a.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getInt("screen_timeout_mins", 2)
AlertDialog.Builder(a).setTitle("Display Awake Timing")
.setSingleChoiceItems(opts, vals.indexOf(cur).coerceAtLeast(0)) { d, w ->
Toast.makeText(a, SystemTools.setDisplayTimeout(a, vals[w]), Toast.LENGTH_LONG).show(); d.dismiss()
}
.setNegativeButton("Cancel", null).show()
}

fun openAccessibility(a: Activity) {
AlertDialog.Builder(a).setTitle("Enable Finger Control")
.setMessage("Tap 'Baarish Screen Control' and turn it ON.\nOn Android 16: App Info -> 3 dots -> Allow restricted settings first.")
.setPositiveButton("Open") { _, _ -> a.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
.setNegativeButton("Cancel", null).show()
}

fun runPermissionWizard(a: Activity) {
requestBasic(a)
val pm = a.getSystemService(Context.POWER_SERVICE) as PowerManager
if (!pm.isIgnoringBatteryOptimizations(a.packageName)) { a.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:${a.packageName}") }); return }
if (!Settings.canDrawOverlays(a)) { a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply { data = Uri.parse("package:${a.packageName}") }); return }
if (!Settings.System.canWrite(a)) { a.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:${a.packageName}") }); return }
val nm = a.getSystemService(NotificationManager::class.java)
if (!nm.isNotificationPolicyAccessGranted) { a.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); return }
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !nm.canUseFullScreenIntent()) { a.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply { data = Uri.parse("package:${a.packageName}") }); return }
AlertDialog.Builder(a).setTitle("Final Android 16 Setup")
.setMessage("Battery, Overlay, Brightness, Display Timeout, DND & Wake are ON! Open App Info -> 3 dots -> Allow restricted settings for SMS & Finger Control.")
.setPositiveButton("App Info") { _, _ -> a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:${a.packageName}") }) }
.setNegativeButton("Done", null).show()
}

fun requestBasic(a: Activity) {
val l = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) l.add(Manifest.permission.BLUETOOTH_CONNECT)
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) l.add(Manifest.permission.POST_NOTIFICATIONS)
val m = l.filter { ContextCompat.checkSelfPermission(a, it) != PackageManager.PERMISSION_GRANTED }
if (m.isNotEmpty()) ActivityCompat.requestPermissions(a, m.toTypedArray(), 100)
}
}

class BaarishBridge(private val act: MainActivity) {
private val mh = Handler(Looper.getMainLooper())
private val p get() = act.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
@JavascriptInterface fun sendChat(t: String) = act.bridgeSendChat(t)
@JavascriptInterface fun sendImageChat(t: String, b: String, m: String) = act.bridgeSendImage(t, b, m)
@JavascriptInterface fun openSpeedDialManager() = mh.post { MainDialogs.showSpeedDial(act) }
@JavascriptInterface fun openDisplayTimeoutPicker() = mh.post { MainDialogs.showTimeout(act) }
@JavascriptInterface fun setDisplayTimeout(m: Int): String = SystemTools.setDisplayTimeout(act, m)
@JavascriptInterface fun saveSpeedDial(l: String, n: String): String = SystemTools.saveSpeedDial(act, l, n)
@JavascriptInterface fun deleteSpeedDial(l: String): String = SystemTools.deleteSpeedDial(act, l)
@JavascriptInterface fun getSpeedDials(): String = SystemTools.getSpeedDials(act).toString()
@JavascriptInterface fun pickImage() = mh.post { act.bridgePickImage() }
@JavascriptInterface fun startVoiceMode() = mh.post { act.bridgeStartVoice() }
@JavascriptInterface fun stopVoiceMode() = mh.post { act.bridgeStopVoice() }
@JavascriptInterface fun setVoiceMuted(m: Boolean) = mh.post { act.bridgeSetMuted(m) }
@JavascriptInterface fun speakText(t: String) = mh.post { act.bridgeSpeak(t) }
@JavascriptInterface fun copyText(t: String) = mh.post { (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Baarish", t)) }
@JavascriptInterface fun toggleWakeService() = mh.post { act.bridgeToggleBg() }
@JavascriptInterface fun openConnect() = mh.post { act.startActivity(Intent(act, ConnectActivity::class.java)) }
@JavascriptInterface fun openAccessibility() = mh.post { MainDialogs.openAccessibility(act) }
@JavascriptInterface fun openPermissions() = mh.post { MainDialogs.runPermissionWizard(act) }
@JavascriptInterface fun clearNativeHistory() = act.bridgeClearHistory()
@JavascriptInterface fun setUserName(n: String) { p.edit().putString("user_name", n.trim()).apply() }
@JavascriptInterface fun setVoiceGender(g: String) { p.edit().putString("voice_gender", g).apply(); mh.post { act.bridgeVoicePreview(g) } }
@JavascriptInterface fun saveVoiceSettings(l: String, s: Float) { p.edit().putString("speech_lang", l).putFloat("tts_speed", s).apply(); mh.post { act.bridgeApplyVoice() } }
@JavascriptInterface fun getNativeState(): String = JSONObject().put("wakeOn", BaarishService.isRunning).put("lang", p.getString("speech_lang", "en-IN")).put("speed", p.getFloat("tts_speed", 1.12f).toDouble()).put("voiceGender", p.getString("voice_gender", "female")).put("userName", p.getString("user_name", "")).put("screenTimeoutMins", p.getInt("screen_timeout_mins", 2)).put("provider", p.getString("active_provider", "gemini")).put("model", p.getString("active_model", "gemini-3.5-flash-lite")).put("lastHeard", BaarishService.lastHeardDebug).toString()
}
