package com.baarish.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ReminderHelper {
    private const val PREF_KEY = "baarish_reminders"
    const val CHANNEL_ID = "baarish_reminders_ch"
    const val ACTION_REMINDER = "com.baarish.assistant.ACTION_REMINDER"

    private fun prefs(context: Context) =
        context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)

    fun loadAll(context: Context): JSONArray {
        val raw = prefs(context).getString(PREF_KEY, "[]") ?: "[]"
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    private fun saveAll(context: Context, arr: JSONArray) {
        prefs(context).edit().putString(PREF_KEY, arr.toString()).apply()
    }

    fun scheduleReminder(
        context: Context,
        type: String,
        target: String,
        message: String,
        triggerTimeMillis: Long
    ): String {
        val cleanType = when (type.lowercase().trim()) {
            "call" -> "call"
            "msg", "message", "sms", "whatsapp" -> "message"
            else -> "task"
        }
        val cleanTarget = target.trim()
        val cleanMsg = message.trim()
        val id = ((System.currentTimeMillis() / 1000L) and 0x7FFFFFFFL).toInt()

        val timeMs = if (triggerTimeMillis <= System.currentTimeMillis() + 5_000L) {
            System.currentTimeMillis() + 60_000L
        } else triggerTimeMillis

        val obj = JSONObject()
            .put("id", id)
            .put("type", cleanType)
            .put("target", cleanTarget)
            .put("message", cleanMsg)
            .put("time_ms", timeMs)
            .put("done", false)

        val arr = loadAll(context)
        arr.put(obj)
        saveAll(context, arr)

        setAlarm(context, id, cleanType, cleanTarget, cleanMsg, timeMs)
        val formatted = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(timeMs))
        val label = when (cleanType) {
            "call" -> "call $cleanTarget"
            "message" -> "message $cleanTarget"
            else -> cleanMsg.ifBlank { cleanTarget }
        }
        return "Reminder set for $formatted to $label."
    }

    fun scheduleRelativeMinutes(
        context: Context,
        type: String,
        target: String,
        message: String,
        minutesFromNow: Int
    ): String {
        val mins = minutesFromNow.coerceAtLeast(1)
        return scheduleReminder(context, type, target, message, System.currentTimeMillis() + mins * 60_000L)
    }

    fun parseAndSchedule(
        context: Context,
        type: String,
        target: String,
        message: String,
        dateTimeStr: String,
        minutesFromNow: Int
    ): String {
        if (minutesFromNow > 0) {
            return scheduleRelativeMinutes(context, type, target, message, minutesFromNow)
        }
        val raw = dateTimeStr.trim()
        if (raw.isNotEmpty()) {
            val fmts = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd H:mm", "dd-MM-yyyy HH:mm", "HH:mm")
            for (pat in fmts) {
                try {
                    val parsed = SimpleDateFormat(pat, Locale.getDefault()).parse(raw) ?: continue
                    val cal = Calendar.getInstance()
                    if (pat == "HH:mm") {
                        val t = Calendar.getInstance().apply { time = parsed }
                        cal.set(Calendar.HOUR_OF_DAY, t.get(Calendar.HOUR_OF_DAY))
                        cal.set(Calendar.MINUTE, t.get(Calendar.MINUTE))
                        cal.set(Calendar.SECOND, 0)
                        if (cal.timeInMillis <= System.currentTimeMillis() + 5_000L) {
                            cal.add(Calendar.DAY_OF_YEAR, 1)
                        }
                    } else {
                        cal.time = parsed
                    }
                    return scheduleReminder(context, type, target, message, cal.timeInMillis)
                } catch (_: Exception) {}
            }
        }
        return scheduleRelativeMinutes(context, type, target, message, 5)
    }

    private fun setAlarm(context: Context, id: Int, type: String, target: String, message: String, timeMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_REMINDER
            putExtra("reminder_id", id)
            putExtra("reminder_type", type)
            putExtra("reminder_target", target)
            putExtra("reminder_message", message)
        }
        val pi = PendingIntent.getBroadcast(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeMs, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeMs, pi)
        }
    }

    fun listPending(context: Context): String {
        val arr = loadAll(context)
        val out = mutableListOf<String>()
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("done", false)) continue
            val t = fmt.format(Date(o.optLong("time_ms")))
            val type = o.optString("type", "task")
            val target = o.optString("target")
            val msg = o.optString("message")
            val desc = when (type) {
                "call" -> "Call $target"
                "message" -> "Message $target${if (msg.isNotBlank()) ": $msg" else ""}"
                else -> msg.ifBlank { target }
            }
            out.add("• [$t] $desc (id=${o.optInt("id")})")
        }
        return if (out.isEmpty()) "No pending reminders." else "Pending Reminders:\n" + out.joinToString("\n")
    }

    fun markDone(context: Context, id: Int) {
        val arr = loadAll(context)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("id") == id) o.put("done", true)
        }
        saveAll(context, arr)
    }

    fun cancelReminder(context: Context, query: String): String {
        val q = query.trim().lowercase()
        val arr = loadAll(context)
        val next = JSONArray()
        var removed = 0
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val hay = "${o.optInt("id")} ${o.optString("target")} ${o.optString("message")}".lowercase()
            if (q.isNotEmpty() && hay.contains(q) && !o.optBoolean("done", false)) {
                val pi = PendingIntent.getBroadcast(
                    context, o.optInt("id"),
                    Intent(context, ReminderReceiver::class.java).apply { action = ACTION_REMINDER },
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pi != null) am.cancel(pi)
                removed++
            } else {
                next.put(o)
            }
        }
        saveAll(context, next)
        return if (removed > 0) "Canceled $removed reminder(s)." else "No matching reminder found for '$query'."
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("reminder_id", 0)
        val type = intent.getStringExtra("reminder_type") ?: "task"
        val target = intent.getStringExtra("reminder_target") ?: ""
        val message = intent.getStringExtra("reminder_message") ?: ""
        ReminderHelper.markDone(context, id)

        val spokenPrompt = when (type) {
            "call" -> "Reminder! It's time to call $target. Should I place the call now?"
            "message" -> "Reminder! It's time to message $target${if (message.isNotBlank()) " saying $message" else ""}. Should I send it now?"
            else -> "Reminder! ${message.ifBlank { target }}. Would you like me to mark it done?"
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                ReminderHelper.CHANNEL_ID, "Baarish Reminders", NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(ch)
        }

        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("spoken_reminder", spokenPrompt)
            putExtra("reminder_type", type)
            putExtra("reminder_target", target)
            putExtra("reminder_message", message)
        }
        val pi = PendingIntent.getActivity(
            context, id + 1000, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, ReminderHelper.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Baarish Reminder")
            .setContentText(spokenPrompt)
            .setStyle(NotificationCompat.BigTextStyle().bigText(spokenPrompt))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(id.coerceAtLeast(100), notif)

        try {
            val svc = Intent(context, BaarishService::class.java).apply {
                action = "ACTION_REMINDER_TRIGGER"
                putExtra("spoken_reminder", spokenPrompt)
                putExtra("reminder_type", type)
                putExtra("reminder_target", target)
                putExtra("reminder_message", message)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(svc)
            else context.startService(svc)
        } catch (_: Exception) {
            try { context.startActivity(openApp) } catch (_: Exception) {}
        }
    }
}
