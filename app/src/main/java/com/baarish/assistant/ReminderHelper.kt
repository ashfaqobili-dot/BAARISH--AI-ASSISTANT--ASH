package com.baarish.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ReminderHelper {

  fun scheduleReminder(context: Context, taskType: String, target: String, msgText: String, label: String, delayMins: Int, atTime: String): String {
    val triggerMs = computeTime(delayMins, atTime) ?: return "Could not understand reminder time. Say e.g. 'in 10 minutes' or 'at 18:30'."
    val id = (System.currentTimeMillis() % 100000).toInt()
    val intent = Intent(context, ReminderReceiver::class.java).apply {
      putExtra("id", id); putExtra("task_type", taskType.lowercase())
      putExtra("target", target); putExtra("msg_text", msgText); putExtra("label", label)
    }
    val pi = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
      else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
    } catch (_: Exception) { am.set(AlarmManager.RTC_WAKEUP, triggerMs, pi) }
    val nice = SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()).format(Date(triggerMs))
    val desc = when (taskType.lowercase()) { "call" -> "call $target"; "message" -> "message $target"; else -> label.ifBlank { target } }
    return "Reminder set to $desc at $nice."
  }

  fun scheduleMorningRoutine(context: Context, hour: Int, minute: Int): String {
    val h = hour.coerceIn(0, 23); val m = minute.coerceIn(0, 59)
    context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit()
      .putBoolean("morning_enabled", true).putInt("morning_hour", h).putInt("morning_min", m).apply()
    val cal = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
      if (timeInMillis <= System.currentTimeMillis() + 5000L) add(Calendar.DAY_OF_YEAR, 1)
    }
    val intent = Intent(context, ReminderReceiver::class.java).apply {
      putExtra("id", 9901); putExtra("task_type", "morning_routine")
    }
    val pi = PendingIntent.getBroadcast(context, 9901, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
      else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    } catch (_: Exception) { am.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi) }
    return String.format(Locale.US, "JARVIS Morning Routine set for %02d:%02d daily!", h, m)
  }

  fun cancelMorningRoutine(context: Context): String {
    context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("morning_enabled", false).apply()
    val pi = PendingIntent.getBroadcast(context, 9901, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
    return "Morning Routine turned off."
  }

  private fun computeTime(delayMins: Int, atTime: String): Long? {
    if (delayMins > 0) return System.currentTimeMillis() + delayMins * 60000L
    val s = atTime.trim(); if (s.isEmpty()) return null
    for (fmt in listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm")) {
      try { return SimpleDateFormat(fmt, Locale.US).parse(s)?.time } catch (_: Exception) {}
    }
    try {
      val parts = s.split(":")
      if (parts.size >= 2) {
        val h = parts[0].trim().toInt(); val m = parts[1].trim().take(2).toInt()
        val cal = Calendar.getInstance().apply {
          set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
          if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
      }
    } catch (_: Exception) {}
    return null
  }
  private fun loadAllSpeedDials(context: Context): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    context.getSharedPreferences("baarish_speed_dial", Context.MODE_PRIVATE).all.forEach { (k, v) -> if (v != null) map[k] = v.toString() }
    val jsonStr = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getString("speed_dials", "[]") ?: "[]"
    try {
      val arr = JSONArray(jsonStr)
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val n = o.optString("name").trim(); val num = o.optString("number").trim()
        if (n.isNotEmpty() && num.isNotEmpty()) map[n] = num
      }
    } catch (_: Exception) {}
    return map
  }

  fun saveSpeedDial(context: Context, slotOrName: String, number: String) {
    val key = slotOrName.trim().ifBlank { return }
    val cleanNum = number.replace(Regex("[^0-9+*#]"), ""); if (cleanNum.isEmpty()) return
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val arr = try { JSONArray(prefs.getString("speed_dials", "[]")) } catch (_: Exception) { JSONArray() }
    val out = JSONArray()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (!o.optString("name").equals(key, true)) out.put(o)
    }
    out.put(JSONObject().put("name", key).put("number", cleanNum))
    prefs.edit().putString("speed_dials", out.toString()).apply()
  }

  fun deleteSpeedDial(context: Context, key: String) {
    context.getSharedPreferences("baarish_speed_dial", Context.MODE_PRIVATE).edit().remove(key).apply()
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val arr = try { JSONArray(prefs.getString("speed_dials", "[]")) } catch (_: Exception) { JSONArray() }
    val out = JSONArray()
    for (i in 0 until arr.length()) {
      val o = arr.optJSONObject(i) ?: continue
      if (!o.optString("name").equals(key.trim(), true)) out.put(o)
    }
    prefs.edit().putString("speed_dials", out.toString()).apply()
  }

  fun getSpeedDialJson(context: Context): String {
    val arr = JSONArray()
    loadAllSpeedDials(context).entries.sortedBy { it.key.lowercase() }.forEach { arr.put(JSONObject().put("name", it.key).put("number", it.value)) }
    return arr.toString()
  }

  fun callSpeedDial(context: Context, query: String): String {
    val all = loadAllSpeedDials(context)
    if (all.isEmpty()) return "No speed dial numbers saved yet. Add them in Settings -> Speed Dial!"
    var q = query.trim().lowercase()
    if (q.contains("speed dial")) q = q.substringAfter("speed dial")
    else if (q.contains("speedial")) q = q.substringAfter("speedial")
    q = q.replace(Regex("\\b(call|dial|to|number|slot|my|the|please|on|speaker|loudspeaker)\\b"), " ").trim(' ', '.', '?', '!')
    val wordNums = mapOf("one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9", "zero" to "0")
    q = wordNums[q] ?: q
    if (q.isEmpty()) return "Your speed dials are: ${all.entries.joinToString(", ") { "${it.key} (${it.value})" }}. Which one should I call?"
    val match = all.entries.firstOrNull { it.key.lowercase() == q }
      ?: all.entries.firstOrNull { it.key.lowercase().contains(q) || q.contains(it.key.lowercase()) }
      ?: return "No speed dial found for '$q'. Saved: ${all.keys.joinToString(", ")}."
    val spk = query.lowercase().contains("speaker") || query.lowercase().contains("loudspeaker")
    return ContactTools.contactTool(context, "make_call", JSONObject().put("contact_name", match.value).put("speakerphone", spk))
  }
}

class ReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val id = intent.getIntExtra("id", 201)
    val type = intent.getStringExtra("task_type") ?: "task"
    val target = intent.getStringExtra("target") ?: ""
    val msg = intent.getStringExtra("msg_text") ?: ""
    val lbl = intent.getStringExtra("label") ?: ""

    if (type == "morning_routine") {
      val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
      if (prefs.getBoolean("morning_enabled", false)) {
        ReminderHelper.scheduleMorningRoutine(context, prefs.getInt("morning_hour", 7), prefs.getInt("morning_min", 0))
      }
      val svc = Intent(context, BaarishService::class.java).apply {
        action = BaarishService.ACTION_REMINDER; putExtra("morning_briefing", true)
      }
      try { ContextCompat.startForegroundService(context, svc) } catch (_: Exception) {}
      return
    }

    val prompt = when (type) {
      "call" -> "Reminder! It's time to call $target. Should I call $target now?"
      "message" -> "Reminder! It's time to message $target: $msg. Should I send it now?"
      else -> "Reminder: ${lbl.ifBlank { target }}"
    }
    val nm = context.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("rem_ch", "Baarish Reminders", NotificationManager.IMPORTANCE_HIGH))
    val notif = NotificationCompat.Builder(context, "rem_ch")
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Baarish Reminder")
      .setContentText(prompt).setPriority(NotificationCompat.PRIORITY_MAX).setAutoCancel(true).build()
    nm.notify(id, notif)

    val svc = Intent(context, BaarishService::class.java).apply {
      action = BaarishService.ACTION_REMINDER; putExtra("reminder_prompt", prompt)
    }
    try { ContextCompat.startForegroundService(context, svc) } catch (_: Exception) {}
  }
}
  
