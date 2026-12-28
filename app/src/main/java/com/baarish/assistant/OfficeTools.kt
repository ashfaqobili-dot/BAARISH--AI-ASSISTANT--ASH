package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.math.pow
import kotlin.math.sqrt

object OfficeTools {

  private var recorder: MediaRecorder? = null
  private var activeFile: File? = null

  fun recordCall(context: Context, start: Boolean): String {
    val acc = BaarishAccessibilityService.instance
    if (start) {
      if (acc != null) {
        val scr = acc.readScreenSummary().lowercase()
        if (scr.contains("record") && !scr.contains("stop")) {
          if (acc.tapByText("Record") || acc.tapByText("Start recording")) return "Tapped your dialer's Record button."
        }
      }
      if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return "Microphone permission missing."
      stopMicRecorder()
      return try {
        ContactTools.enableSpeakerAfterDial(context)
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        val outFile = File(dir, "call_${System.currentTimeMillis()}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        rec.apply {
          setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
          setAudioEncoder(MediaRecorder.AudioEncoder.AAC); setOutputFile(outFile.absolutePath); prepare(); start()
        }
        recorder = rec; activeFile = outFile
        "Recording via speakerphone mic now."
      } catch (_: Exception) { "Android blocked mic recording during call. Tap your dialer's Record button if shown." }
    } else {
      var msg = stopMicRecorder()
      if (acc != null && (acc.tapByText("Stop recording") || acc.tapByText("Stop"))) msg = "Stopped dialer call recording."
      return msg
    }
  }

  private fun stopMicRecorder(): String {
    val f = activeFile
    return try {
      recorder?.stop(); recorder?.release(); recorder = null; activeFile = null
      if (f != null) "Saved call recording to ${f.name}." else "Recording stopped."
    } catch (_: Exception) {
      try { recorder?.release() } catch (_: Exception) {}; recorder = null; activeFile = null; "Recording stopped."
    }
  }
  private fun waitTap(acc: BaarishAccessibilityService, labels: List<String>, tries: Int = 8): Boolean {
    for (i in 0 until tries) {
      try { Thread.sleep(360) } catch (_: Exception) {}
      for (l in labels) { if (acc.tapByText(l)) return true }
    }
    return false
  }

  private fun lookupEmailInContacts(context: Context, nameQuery: String): String? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
    val q = nameQuery.trim().lowercase()
    if (q.isEmpty()) return null
    context.contentResolver.query(
      ContactsContract.CommonDataKinds.Email.CONTENT_URI,
      arrayOf(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME, ContactsContract.CommonDataKinds.Email.ADDRESS),
      null, null, null
    )?.use { c ->
      val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME)
      val ei = c.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
      while (c.moveToNext()) {
        val n = c.getString(ni)?.lowercase() ?: ""
        val em = c.getString(ei)?.trim() ?: ""
        if (em.contains("@") && (n == q || n.contains(q) || em.lowercase().contains(q))) return em
      }
    }
    return null
  }

  fun manageEmail(context: Context, action: String, query: String, to: String, subject: String, body: String): String {
    val act = action.lowercase().trim()
    val acc = BaarishAccessibilityService.instance
    val gmailPkg = "com.google.android.gm"

    if (act in listOf("write", "draft", "send")) {
      var targetTo = to.trim()
      if (targetTo.isNotEmpty() && !targetTo.contains("@")) {
        targetTo = lookupEmailInContacts(context, targetTo) ?: targetTo
      }
      if (targetTo.isNotEmpty() && !targetTo.contains("@")) {
        return "I couldn't find an email address for '$targetTo' in your contacts. Ask the user for their email address."
      }
      val uri = Uri.parse("mailto:${Uri.encode(targetTo)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
      val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
        if (context.packageManager.getLaunchIntentForPackage(gmailPkg) != null) setPackage(gmailPkg)
      }
      ContactTools.safeStart(context, intent)
      if (acc == null) return "Opened Gmail compose for $targetTo. Enable Finger Control so I can auto-send!"
      try { Thread.sleep(1400) } catch (_: Exception) {}
      if (act == "send") {
        if (waitTap(acc, listOf("Send"), 7)) return "Email sent to $targetTo."
        return "Prepared email to $targetTo, could not tap Send automatically.\n${acc.readScreenSummary()}"
      }
      if (act == "draft") {
        acc.pressNav("back")
        return "Saved email draft to $targetTo."
      }
      return "Prepared email compose for $targetTo. Ask user if they want to send it now.\n${acc.readScreenSummary()}"
    }

    val gmail = context.packageManager.getLaunchIntentForPackage(gmailPkg) ?: return "Gmail app not found."
    ContactTools.safeStart(context, gmail)
    if (acc == null) return "Opened Gmail. Enable Finger Control so I can read and reply!"
    try { Thread.sleep(1200) } catch (_: Exception) {}

    return when (act) {
      "spam" -> {
        if (!waitTap(acc, listOf("Open navigation drawer"), 4)) acc.tapPercent(8f, 7f)
        try { Thread.sleep(700) } catch (_: Exception) {}
        if (!acc.scrollAndTap("Spam", 2)) return "Could not open Spam.\n${acc.readScreenSummary()}"
        try { Thread.sleep(1000) } catch (_: Exception) {}
        "GMAIL SPAM:\n${acc.readScreenSummary()}"
      }
      "unread" -> {
        if (waitTap(acc, listOf("Search in mail", "Search"), 5)) {
          try { Thread.sleep(450) } catch (_: Exception) {}
          acc.typeText("is:unread", null, true)
          try { Thread.sleep(1200) } catch (_: Exception) {}
        }
        "GMAIL UNREAD EMAILS:\n${acc.readScreenSummary()}"
      }
      "search" -> {
        if (waitTap(acc, listOf("Search in mail", "Search"), 5)) {
          try { Thread.sleep(450) } catch (_: Exception) {}
          acc.typeText(query, null, true)
          try { Thread.sleep(1200) } catch (_: Exception) {}
        }
        "GMAIL SEARCH ($query):\n${acc.readScreenSummary()}"
      }
      "read" -> {
        if (query.isNotBlank()) {
          if (!acc.scrollAndTap(query, 1) && waitTap(acc, listOf("Search in mail", "Search"), 4)) {
            try { Thread.sleep(400) } catch (_: Exception) {}
            acc.typeText(query, null, true)
            try { Thread.sleep(1200) } catch (_: Exception) {}
            acc.tapByText(query)
          }
        } else {
          val scr = acc.readScreenSummary()
          val mailLine = scr.lines().firstOrNull { line ->
            val yp = line.substringAfterLast(",").substringBefore("%)").toIntOrNull() ?: 0
            line.startsWith("[") && yp in 18..85 && !line.contains("Compose", true) && !line.contains("Search", true)
          }
          val id = mailLine?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
          if (id != null) acc.tapById(id)
        }
        try { Thread.sleep(1100) } catch (_: Exception) {}
        "GMAIL EMAIL CONTENT:\n${acc.readScreenSummary()}"
      }
      "reply" -> {
        if (query.isNotBlank()) {
          acc.tapByText(query)
          try { Thread.sleep(900) } catch (_: Exception) {}
        }
        if (!acc.scrollAndTap("Reply", 2)) return "Could not find Reply button.\n${acc.readScreenSummary()}"
        try { Thread.sleep(700) } catch (_: Exception) {}
        if (body.isNotBlank()) {
          acc.typeText(body, null, false)
          try { Thread.sleep(450) } catch (_: Exception) {}
          if (waitTap(acc, listOf("Send"), 5)) return "Replied to email: '$body'."
        }
        "Opened email reply.\n${acc.readScreenSummary()}"
      }
      else -> "GMAIL INBOX:\n${acc.readScreenSummary()}"
    }
  }
  fun linkedinAssistant(context: Context, action: String, postText: String, query: String = ""): String {
    val act = action.lowercase().trim()
    if (act == "search" && query.isNotBlank()) {
      val acc = BaarishAccessibilityService.instance
      val li = context.packageManager.getLaunchIntentForPackage("com.linkedin.android") ?: return "LinkedIn app not installed."
      ContactTools.safeStart(context, li)
      if (acc == null) return "Opened LinkedIn. Enable Finger Control to search!"
      try { Thread.sleep(1300) } catch (_: Exception) {}
      if (!waitTap(acc, listOf("Search"), 5)) acc.tapPercent(45f, 7f)
      try { Thread.sleep(450) } catch (_: Exception) {}
      acc.typeText(query, null, true)
      try { Thread.sleep(1200) } catch (_: Exception) {}
      return "LINKEDIN SEARCH ($query):\n${acc.readScreenSummary()}"
    }
    return AppAgentTools.linkedinPro(context, action, postText)
  }

  fun createNote(context: Context, title: String, content: String): String {
    MemoryBrain(context).saveFact("note_${title.ifBlank { "memo" }}", content)
    val pm = context.packageManager
    val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    val noteApp = apps.firstOrNull {
      val l = it.loadLabel(pm).toString().lowercase()
      l.contains("note") || l.contains("keep")
    }
    val acc = BaarishAccessibilityService.instance
    if (noteApp == null || acc == null) {
      return "Saved note '${title.ifBlank { "Note" }}' into Baarish memory: $content"
    }
    val launch = pm.getLaunchIntentForPackage(noteApp.activityInfo.packageName) ?: return "Saved note in Baarish memory."
    ContactTools.safeStart(context, launch)
    try { Thread.sleep(1200) } catch (_: Exception) {}
    val tappedNew = acc.tapByText("New note") || acc.tapByText("Take a note") || acc.tapByText("Create") || acc.tapByText("Add") || acc.tapByText("New")
    if (!tappedNew) acc.tapPercent(88f, 89f)
    try { Thread.sleep(800) } catch (_: Exception) {}
    if (title.isNotBlank()) acc.typeText(title, "Title", false)
    if (!acc.typeText(content, "Note", false)) acc.typeText(content, null, false)
    try { Thread.sleep(400) } catch (_: Exception) {}
    if (!acc.tapByText("Save") && !acc.tapByText("Done")) acc.pressNav("back")
    return "Saved note in ${noteApp.loadLabel(pm)}: $content"
  }

  fun evaluateMath(rawExpr: String): String {
    return try {
      val s = rawExpr.lowercase().replace("x", "*").replace("×", "*").replace("÷", "/").replace(",", "")
        .replace(Regex("(\\d+(?:\\.\\d+)?)%\\s*(?:of|on)\\s*(\\d+(?:\\.\\d+)?)")) { m -> "(${m.groupValues[1]}/100.0*${m.groupValues[2]})" }
        .replace(Regex("(\\d+(?:\\.\\d+)?)%")) { m -> "(${m.groupValues[1]}/100.0)" }
        .replace(" ", "")
      var pos = 0
      fun peek() = if (pos < s.length) s[pos] else '\u0000'
      fun eat(c: Char) = if (peek() == c) { pos++; true } else false
      lateinit var parseExpr: () -> Double
      fun parseFactor(): Double {
        if (eat('+')) return parseFactor()
        if (eat('-')) return -parseFactor()
        val start = pos
        val x = when {
          eat('(') -> parseExpr().also { eat(')') }
          peek() in '0'..'9' || peek() == '.' -> {
            while (peek() in '0'..'9' || peek() == '.') pos++
            s.substring(start, pos).toDouble()
          }
          peek() in 'a'..'z' -> {
            while (peek() in 'a'..'z') pos++
            val fn = s.substring(start, pos)
            val arg = parseFactor()
            if (fn == "sqrt") sqrt(arg) else throw IllegalArgumentException("Unknown $fn")
          }
          else -> throw IllegalArgumentException("Bad char")
        }
        return if (eat('^')) x.pow(parseFactor()) else x
      }
      fun parseTerm(): Double {
        var x = parseFactor()
        while (true) when {
          eat('*') -> x *= parseFactor()
          eat('/') -> x /= parseFactor()
          else -> return x
        }
      }
      parseExpr = {
        var x = parseTerm()
        while (true) when {
          eat('+') -> x += parseTerm()
          eat('-') -> x -= parseTerm()
          else -> break
        }
        x
      }
      val ans = parseExpr()
      val formatted = if (ans % 1.0 == 0.0 && abs(ans) < 1e12) ans.toLong().toString() else String.format(java.util.Locale.US, "%.4f", ans).trimEnd('0').trimEnd('.')
      "Result: $formatted"
    } catch (_: Exception) { "Could not parse expression '$rawExpr'." }
  }
  private fun abs(v: Double) = if (v < 0) -v else v
}
