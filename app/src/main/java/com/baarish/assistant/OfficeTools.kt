package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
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

    fun manageEmail(context: Context, action: String, query: String, to: String, subject: String, body: String): String {
        val act = action.lowercase().trim()
        val acc = BaarishAccessibilityService.instance
        if (act == "write" || act == "draft" || act == "send") {
            val uri = Uri.parse("mailto:${Uri.encode(to)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
            ContactTools.safeStart(context, Intent(Intent.ACTION_SENDTO, uri))
            try { Thread.sleep(1300) } catch (_: Exception) {}
            if (acc != null && act == "send" && acc.tapByText("Send")) return "Email sent to $to."
            if (acc != null && act == "draft") { acc.pressNav("back"); return "Saved email draft to $to." }
            return "Opened email compose window for $to."
        }
        val gmail = context.packageManager.getLaunchIntentForPackage("com.google.android.gm") ?: return "Gmail app not found."
        if (acc == null) { ContactTools.safeStart(context, gmail); return "Opened Gmail. Enable Finger Control so I can read it!" }
        ContactTools.safeStart(context, gmail); try { Thread.sleep(1200) } catch (_: Exception) {}
        return when (act) {
            "spam" -> {
                if (!acc.tapByText("Open navigation drawer")) acc.tapPercent(8f, 7f)
                try { Thread.sleep(800) } catch (_: Exception) {}
                if (!acc.tapByText("Spam")) { acc.scrollScreen("down"); try { Thread.sleep(600) } catch (_: Exception) {}; acc.tapByText("Spam") }
                try { Thread.sleep(1000) } catch (_: Exception) {}
                "GMAIL SPAM:\n${acc.readScreenSummary()}"
            }
            "search" -> {
                if (acc.tapByText("Search in mail") || acc.tapByText("Search")) {
                    try { Thread.sleep(500) } catch (_: Exception) {}; acc.typeText(query, null, true); try { Thread.sleep(1200) } catch (_: Exception) {}
                }
                "GMAIL SEARCH:\n${acc.readScreenSummary()}"
            }
            else -> "GMAIL INBOX:\n${acc.readScreenSummary()}"
        }
    }

    fun linkedinAssistant(context: Context, action: String, postText: String): String {
        val li = context.packageManager.getLaunchIntentForPackage("com.linkedin.android")
            ?: return "LinkedIn app is not installed on this phone."
        val acc = BaarishAccessibilityService.instance
        ContactTools.safeStart(context, li)
        if (acc == null) return "Opened LinkedIn. Turn on Finger Control so I can read notifications and draft posts!"
        try { Thread.sleep(1500) } catch (_: Exception) {}
        return when (action.lowercase().trim()) {
            "notifications" -> {
                acc.tapByText("Notifications"); try { Thread.sleep(1200) } catch (_: Exception) {}
                "LINKEDIN NOTIFICATIONS:\n${acc.readScreenSummary()}"
            }
            "messages" -> {
                if (!acc.tapByText("Messaging")) acc.tapPercent(91f, 7f)
                try { Thread.sleep(1200) } catch (_: Exception) {}
                "LINKEDIN MESSAGES:\n${acc.readScreenSummary()}"
            }
            "post", "draft" -> {
                if (!acc.tapByText("Post")) acc.tapByText("Start a post")
                try { Thread.sleep(1000) } catch (_: Exception) {}
                acc.typeText(postText, null, false)
                try { Thread.sleep(600) } catch (_: Exception) {}
                if (action.equals("post", true)) {
                    if (acc.tapByText("Post")) return "Published your LinkedIn post!"
                } else {
                    acc.pressNav("back"); try { Thread.sleep(500) } catch (_: Exception) {}
                    acc.tapByText("Save")
                    return "Drafted your LinkedIn post!"
                }
                "Typed your LinkedIn post on screen."
            }
            else -> "Opened LinkedIn.\n${acc.readScreenSummary()}"
        }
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
            var s = rawExpr.lowercase().replace("x", "*").replace("×", "*").replace("÷", "/").replace(",", "")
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
