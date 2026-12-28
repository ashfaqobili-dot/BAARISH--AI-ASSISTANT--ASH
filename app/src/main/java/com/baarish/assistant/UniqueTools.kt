package com.baarish.assistant

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object UniqueTools {

  private class ExtrasDb(c: Context) : SQLiteOpenHelper(c, "baarish_extras.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
      db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, amount REAL, item TEXT, ts INTEGER)")
      db.execSQL("CREATE TABLE udhaar (id INTEGER PRIMARY KEY AUTOINCREMENT, person TEXT, amount REAL, dir TEXT, note TEXT, settled INTEGER DEFAULT 0, ts INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
  }

  fun logExpense(context: Context, amount: Double, item: String): String {
    if (amount <= 0) return "Tell me a valid amount spent."
    val label = item.trim().ifEmpty { "misc" }
    ExtrasDb(context).writableDatabase.use { db ->
      db.insert("expenses", null, ContentValues().apply {
        put("amount", amount); put("item", label); put("ts", System.currentTimeMillis())
      })
    }
    return "Logged ₹${amount.toInt()} for $label."
  }

  fun expenseSummary(context: Context, period: String = "week"): String {
    val cal = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
      when (period.lowercase()) {
        "month" -> set(Calendar.DAY_OF_MONTH, 1)
        "week" -> add(Calendar.DAY_OF_YEAR, -6)
      }
    }
    var total = 0.0
    val items = mutableListOf<String>()
    ExtrasDb(context).readableDatabase.use { db ->
      db.rawQuery("SELECT amount, item FROM expenses WHERE ts >= ? ORDER BY ts DESC", arrayOf(cal.timeInMillis.toString())).use { c ->
        while (c.moveToNext()) {
          val a = c.getDouble(0); total += a
          if (items.size < 6) items.add("${c.getString(1)} (₹${a.toInt()})")
        }
      }
    }
    if (items.isEmpty()) return "No expenses logged for this $period."
    return "Total spent ($period): ₹${total.toInt()}. Recent: ${items.joinToString(", ")}."
  }

  fun addUdhaar(context: Context, person: String, amount: Double, owesMe: Boolean, note: String = ""): String {
    val who = person.trim()
    if (who.isEmpty() || amount <= 0) return "Need person's name and valid amount."
    ExtrasDb(context).writableDatabase.use { db ->
      db.insert("udhaar", null, ContentValues().apply {
        put("person", who); put("amount", amount)
        put("dir", if (owesMe) "owed_to_me" else "i_owe")
        put("note", note.trim()); put("settled", 0); put("ts", System.currentTimeMillis())
      })
    }
    return if (owesMe) "Noted: $who owes you ₹${amount.toInt()}." else "Noted: You owe $who ₹${amount.toInt()}."
  }

  fun settleUdhaar(context: Context, person: String): String {
    val rows = ExtrasDb(context).writableDatabase.use { db ->
      db.update("udhaar", ContentValues().apply { put("settled", 1) }, "LOWER(person) LIKE ? AND settled = 0", arrayOf("%${person.trim().lowercase()}%"))
    }
    return if (rows > 0) "Marked udhaar with $person as settled!" else "No pending udhaar found for '$person'."
  }

  fun listUdhaar(context: Context): String {
    val owedToMe = mutableListOf<String>(); val iOwe = mutableListOf<String>()
    ExtrasDb(context).readableDatabase.use { db ->
      db.rawQuery("SELECT person, amount, dir, note FROM udhaar WHERE settled = 0 ORDER BY ts DESC", null).use { c ->
        while (c.moveToNext()) {
          val p = c.getString(0); val a = c.getDouble(1).toInt(); val d = c.getString(2); val n = c.getString(3)
          val txt = if (n.isNotBlank()) "$p: ₹$a ($n)" else "$p: ₹$a"
          if (d == "owed_to_me") owedToMe.add(txt) else iOwe.add(txt)
        }
      }
    }
    if (owedToMe.isEmpty() && iOwe.isEmpty()) return "All clear! No pending udhaar right now."
    return buildString {
      if (owedToMe.isNotEmpty()) append("Owed to you: ${owedToMe.joinToString(", ")}. ")
      if (iOwe.isNotEmpty()) append("You owe: ${iOwe.joinToString(", ")}.")
    }.trim()
  }
  fun dailyBriefing(context: Context, cityInput: String = "", online: Boolean = true): String {
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val now = SimpleDateFormat("EEEE, dd MMM, hh:mm a", Locale.getDefault()).format(Date())
    val bat = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val calSummary = try { CalendarTools.listEvents(context, 1) } catch (_: Exception) { "No calendar data." }
    val exp = expenseSummary(context, "today")
    val udh = listUdhaar(context)

    var city = cityInput.trim()
    if (city.isEmpty()) {
      try {
        MemoryBrain(context).readableDatabase.rawQuery("SELECT fact FROM memories WHERE topic='city' ORDER BY ts DESC LIMIT 1", null).use { c ->
          if (c.moveToFirst()) city = c.getString(0)
        }
      } catch (_: Exception) {}
    }
    if (city.isEmpty()) city = prefs.getString("user_city", "") ?: ""
    val weather = if (online && city.isNotEmpty()) try { NetTools.fetchWeather(city) } catch (_: Exception) { "" } else ""
    val notifs = if (BaarishAccessibilityService.instance != null) try { SystemTools.readNotifications().take(500) } catch (_: Exception) { "" } else ""

    return buildString {
      append("BRIEFING: $now | Battery: $bat%.\n")
      if (weather.isNotEmpty()) append("Weather ($city): $weather\n")
      append("Today's Calendar: $calSummary\n")
      append("Money: $exp $udh\n")
      if (notifs.isNotEmpty()) append("$notifs")
    }.trim()
  }

  fun runMacro(context: Context, macroName: String, focusMins: Int = 45): String {
    val m = macroName.lowercase().trim()
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    return when {
      m.contains("sleep") || m.contains("night") -> {
        SystemTools.toggleDnd(context, true)
        SystemTools.adjustBrightness(context, "decrease", 70)
        SystemTools.adjustVolume(context, "decrease", 10, "media")
        SystemTools.lockScreen()
        "Sleep mode activated: DND on, brightness lowered, volume muted, screen locked. Goodnight!"
      }
      m.contains("gym") || m.contains("workout") -> {
        SystemTools.bluetoothControl(context, "on", "")
        SystemTools.adjustVolume(context, "increase", 10, "media")
        AppAgentTools.neptunePro(context, "play", "")
        "Gym mode ready: Bluetooth on, volume up, and music started!"
      }
      m.contains("driv") || m.contains("bike") -> {
        SystemTools.bluetoothControl(context, "on", "")
        SystemTools.setRingerMode(context, "sound")
        SystemTools.mapsSearch(context, "", false)
        "Driving mode on: Bluetooth and sound ready, Maps opened."
      }
      m.contains("study") || m.contains("focus") -> {
        val mins = focusMins.coerceIn(5, 240)
        prefs.edit().putLong("focus_until_ts", System.currentTimeMillis() + mins * 60000L).apply()
        SystemTools.toggleDnd(context, true)
        "Study Focus Guardian ON for $mins minutes! DND enabled and distracting apps will be blocked."
      }
      else -> {
        val saved = getCustomMacro(context, m)
        if (saved != null) "CUSTOM MACRO ($macroName) — execute these steps using your tools: $saved"
        else "Unknown macro '$macroName'. Try Sleep, Gym, Driving, or Study mode—or teach me a custom one!"
      }
    }
  }

  fun saveCustomMacro(context: Context, name: String, steps: String): String {
    val k = name.trim().lowercase(); val v = steps.trim()
    if (k.isEmpty() || v.isEmpty()) return "Need both macro name and steps."
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val obj = try { JSONObject(prefs.getString("custom_macros", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
    obj.put(k, v)
    prefs.edit().putString("custom_macros", obj.toString()).apply()
    return "Saved routine '$name': $v"
  }

  fun getCustomMacro(context: Context, name: String): String? {
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val obj = try { JSONObject(prefs.getString("custom_macros", "{}") ?: "{}") } catch (_: Exception) { return null }
    val q = name.trim().lowercase()
    for (k in obj.keys()) { if (q.contains(k) || k.contains(q)) return obj.optString(k) }
    return null
  }
  fun isFocusActive(context: Context): Boolean {
    val until = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getLong("focus_until_ts", 0L)
    return until > System.currentTimeMillis()
  }

  fun stopFocus(context: Context): String {
    context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putLong("focus_until_ts", 0L).apply()
    SystemTools.toggleDnd(context, false)
    return "Study Focus Guardian turned off."
  }

  fun takeSelfie(context: Context, delaySec: Int = 3, frontCamera: Boolean = true): String {
    val acc = BaarishAccessibilityService.instance
    val cam = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    if (context.packageManager.resolveActivity(cam, 0) != null) ContactTools.safeStart(context, cam)
    else ContactTools.launchApp(context, "camera")
    if (acc == null) return "Opened Camera. Enable Finger Control so I can press the shutter automatically!"

    try { Thread.sleep(1300) } catch (_: Exception) {}
    if (frontCamera) {
      val scr = acc.readScreenSummary().lowercase()
      if (!scr.contains("rear")) {
        acc.tapByText("Switch camera") || acc.tapByText("Front camera") || acc.tapByText("Flip")
      }
    }
    val waitMs = (delaySec.coerceIn(1, 10) * 1000L)
    Handler(Looper.getMainLooper()).post { Toast.makeText(context, "Smile! Taking photo in ${delaySec}s...", Toast.LENGTH_SHORT).show() }
    try { Thread.sleep(waitMs) } catch (_: Exception) {}
    val clicked = acc.tapByText("Shutter") || acc.tapByText("Take picture") || acc.tapByText("Take photo") || acc.tapByText("Capture")
    if (!clicked) acc.tapPercent(50f, 86f)
    return "Captured photo!"
  }

  fun comfortCare(context: Context, playMusic: Boolean = true): String {
    SystemTools.adjustBrightness(context, "decrease", 30)
    SystemTools.toggleDnd(context, true)
    if (playMusic) AppAgentTools.neptunePro(context, "play", "")
    return "Turned on DND, softened screen brightness${if (playMusic) ", and started calming music" else ""}. Take a deep breath—I'm right here."
  }
}
  
