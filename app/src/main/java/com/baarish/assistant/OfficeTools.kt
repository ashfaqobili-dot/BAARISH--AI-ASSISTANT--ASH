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

object OfficeTools {

    private var recorder: MediaRecorder? = null
    private var activeFile: File? = null

    fun recordCall(context: Context, start: Boolean): String {
        val acc = BaarishAccessibilityService.instance
        if (start) {
            if (acc != null) {
                val scr = acc.readScreenSummary().lowercase()
                if (scr.contains("record") && !scr.contains("stop")) {
                    if (acc.tapByText("Record") || acc.tapByText("Start recording")) {
                        return "Tapped your dialer's Record button."
                    }
                }
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return "Microphone permission not granted."
            }
            stopMicRecorder()
            return try {
                ContactTools.enableSpeakerAfterDial(context)
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
                val outFile = File(dir, "call_${System.currentTimeMillis()}.m4a")
                val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                rec.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setOutputFile(outFile.absolutePath)
                    prepare(); start()
                }
                recorder = rec; activeFile = outFile
                "Recording via speakerphone mic now."
            } catch (_: Exception) {
                "Android blocked mic recording during an active call. Tap your dialer's built-in Record button if shown."
            }
        } else {
            var msg = stopMicRecorder()
            if (acc != null && (acc.tapByText("Stop recording") || acc.tapByText("Stop"))) {
                msg = "Stopped dialer call recording."
            }
            return msg
        }
    }

    private fun stopMicRecorder(): String {
        val f = activeFile
        return try {
            recorder?.stop(); recorder?.release(); recorder = null; activeFile = null
            if (f != null) "Saved call recording to ${f.name}." else "Recording stopped."
        } catch (_: Exception) {
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null; activeFile = null
            "Call recording stopped."
        }
    }

    fun manageEmail(context: Context, action: String, query: String, to: String, subject: String, body: String): String {
        val act = action.lowercase().trim()
        val acc = BaarishAccessibilityService.instance

        if (act == "write" || act == "draft" || act == "send") {
            val uri = Uri.parse("mailto:${Uri.encode(to)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
            ContactTools.safeStart(context, Intent(Intent.ACTION_SENDTO, uri))
            try { Thread.sleep(1300) } catch (_: Exception) {}
            if (acc != null && act == "send") {
                if (acc.tapByText("Send")) return "Email sent to $to."
            }
            if (acc != null && act == "draft") {
                acc.pressNav("back")
                try { Thread.sleep(400) } catch (_: Exception) {}
                return "Saved email draft to $to."
            }
            return "Opened email compose window for $to."
        }

        val gmail = context.packageManager.getLaunchIntentForPackage("com.google.android.gm")
            ?: return "Gmail app not found on this phone."
        if (acc == null) {
            ContactTools.safeStart(context, gmail)
            return "Opened Gmail. Enable Finger Control in Settings so I can read your inbox and spam folder!"
        }

        ContactTools.safeStart(context, gmail)
        try { Thread.sleep(1200) } catch (_: Exception) {}

        when (act) {
            "spam" -> {
                if (!acc.tapByText("Open navigation drawer")) acc.tapPercent(8f, 7f)
                try { Thread.sleep(800) } catch (_: Exception) {}
                if (!acc.tapByText("Spam")) {
                    acc.scrollScreen("down")
                    try { Thread.sleep(600) } catch (_: Exception) {}
                    acc.tapByText("Spam")
                }
                try { Thread.sleep(1000) } catch (_: Exception) {}
                return "GMAIL SPAM SCREEN:\n${acc.readScreenSummary()}"
            }
            "search" -> {
                if (acc.tapByText("Search in mail") || acc.tapByText("Search")) {
                    try { Thread.sleep(500) } catch (_: Exception) {}
                    acc.typeText(query, null, true)
                    try { Thread.sleep(1200) } catch (_: Exception) {}
                }
                return "GMAIL SEARCH RESULTS:\n${acc.readScreenSummary()}"
            }
            else -> {
                return "GMAIL INBOX SCREEN:\n${acc.readScreenSummary()}"
            }
        }
    }
}
