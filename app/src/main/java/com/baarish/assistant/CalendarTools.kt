package com.baarish.assistant

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object CalendarTools {

    private fun hasPerm(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun getCalendarId(context: Context): Long {
        val uri = CalendarContract.Calendars.CONTENT_URI
        val proj = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
        var fallback = 1L
        context.contentResolver.query(uri, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0); val primary = c.getInt(1); val access = c.getInt(2)
                if (access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) {
                    fallback = id
                    if (primary == 1) return id
                }
            }
        }
        return fallback
    }

    private fun parseDateTime(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val formats = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "dd-MM-yyyy HH:mm", "yyyy-MM-dd")
        for (fmt in formats) {
            try { return SimpleDateFormat(fmt, Locale.US).parse(s)?.time } catch (_: Exception) {}
        }
        return null
    }

    fun listEvents(context: Context, daysAhead: Int = 7): String {
        if (!hasPerm(context)) return "Calendar permission not granted. Open Settings -> Lock-Screen, Battery & SMS."
        val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        val end = start + daysAhead.coerceIn(1, 30) * 86400000L
        val proj = arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.EVENT_LOCATION)
        val out = mutableListOf<String>()
        val fmt = SimpleDateFormat("EEE dd MMM hh:mm a", Locale.getDefault())
        CalendarContract.Instances.query(context.contentResolver, proj, start, end)?.use { c ->
            while (c.moveToNext() && out.size < 15) {
                val id = c.getLong(0); val title = c.getString(1) ?: "Untitled"
                val begin = fmt.format(Date(c.getLong(2)))
                val loc = c.getString(3)?.takeIf { it.isNotBlank() }?.let { " @ $it" } ?: ""
                out.add("ID:$id | $title | $begin$loc")
            }
        }
        return if (out.isEmpty()) "No calendar events in the next $daysAhead days." else out.joinToString("\n")
    }

    fun addEvent(context: Context, title: String, startStr: String, durationMins: Int, location: String): String {
        if (!hasPerm(context)) return "Calendar permission not granted."
        val startMs = parseDateTime(startStr) ?: return "Could not understand date/time '$startStr'. Use format YYYY-MM-DD HH:MM."
        val endMs = startMs + durationMins.coerceAtLeast(15) * 60000L
        val cv = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, getCalendarId(context))
            put(CalendarContract.Events.TITLE, title.ifBlank { "Baarish Event" })
            put(CalendarContract.Events.DTSTART, startMs)
            put(CalendarContract.Events.DTEND, endMs)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            if (location.isNotBlank()) put(CalendarContract.Events.EVENT_LOCATION, location)
        }
        val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, cv)
        val nice = SimpleDateFormat("EEE dd MMM hh:mm a", Locale.getDefault()).format(Date(startMs))
        return if (uri != null) "Added '$title' on $nice to your calendar." else "Could not add event."
    }

    private fun findEventId(context: Context, idOrTitle: String): Long? {
        idOrTitle.trim().toLongOrNull()?.let { return it }
        val q = idOrTitle.trim().lowercase()
        val now = System.currentTimeMillis() - 86400000L
        val proj = arrayOf(CalendarContract.Events._ID, CalendarContract.Events.TITLE)
        context.contentResolver.query(CalendarContract.Events.CONTENT_URI, proj, "${CalendarContract.Events.DTSTART} >= ?", arrayOf(now.toString()), null)?.use { c ->
            while (c.moveToNext()) {
                val t = c.getString(1)?.lowercase() ?: ""
                if (t == q || t.contains(q)) return c.getLong(0)
            }
        }
        return null
    }

    fun editEvent(context: Context, target: String, newTitle: String, newStartStr: String, newDurationMins: Int, newLocation: String): String {
        if (!hasPerm(context)) return "Calendar permission not granted."
        val id = findEventId(context, target) ?: return "Could not find calendar event matching '$target'."
        val cv = ContentValues()
        if (newTitle.isNotBlank()) cv.put(CalendarContract.Events.TITLE, newTitle)
        if (newLocation.isNotBlank()) cv.put(CalendarContract.Events.EVENT_LOCATION, newLocation)
        parseDateTime(newStartStr)?.let { s ->
            cv.put(CalendarContract.Events.DTSTART, s)
            cv.put(CalendarContract.Events.DTEND, s + newDurationMins.coerceAtLeast(15) * 60000L)
        }
        if (cv.size() == 0) return "No changes provided to update."
        val rows = context.contentResolver.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), cv, null, null)
        return if (rows > 0) "Updated calendar event." else "Could not update event."
    }

    fun deleteEvent(context: Context, target: String): String {
        if (!hasPerm(context)) return "Calendar permission not granted."
        val id = findEventId(context, target) ?: return "Could not find calendar event matching '$target'."
        val rows = context.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null)
        return if (rows > 0) "Deleted event from your calendar." else "Could not delete event."
    }
}
