package com.baarish.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri

object WhatsAppTools {

    private fun findWaPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            if (pm.getLaunchIntentForPackage(pkg) != null) return pkg
        }
        return null
    }

    private fun formatWaNumber(num: String): String {
        var d = num.replace(Regex("[^0-9+]"), "").removePrefix("+")
        if (d.length == 10) d = "91$d" else if (d.startsWith("0") && d.length == 11) d = "91" + d.substring(1)
        return d
    }

    private fun waitAndTap(acc: BaarishAccessibilityService, labels: List<String>, maxTries: Int = 10): Boolean {
        for (i in 0 until maxTries) {
            try { Thread.sleep(380) } catch (_: Exception) {}
            for (lbl in labels) {
                if (acc.tapByText(lbl)) return true
            }
        }
        return false
    }

    fun sendMessage(context: Context, contactQuery: String, message: String): String {
        val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
        val acc = BaarishAccessibilityService.instance
        val matches = ContactTools.findMatches(context, contactQuery)
        if (matches.size > 1) return "Multiple contacts matched: ${matches.take(4).joinToString(", ") { it.first }}. Ask which one."

        if (matches.size == 1) {
            val (mName, num) = matches.first()
            val d = formatWaNumber(num)
            val uri = Uri.parse("whatsapp://send?phone=$d&text=${Uri.encode(message)}")
            ContactTools.safeStart(context, Intent(Intent.ACTION_VIEW, uri).apply { setPackage(pkg) })
            if (acc != null && message.isNotEmpty()) {
                if (waitAndTap(acc, listOf("Send"), 10)) return "Sent WhatsApp message to $mName."
                return "Opened WhatsApp chat for $mName with your message ready."
            }
            return "Opened WhatsApp chat for $mName."
        }

        // If contact not in Phone Contacts, search inside WhatsApp directly using Accessibility!
        if (acc == null) return "Contact '$contactQuery' not found, and Finger Control (Accessibility) is OFF."
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "Cannot open WhatsApp."
        ContactTools.safeStart(context, launch)
        try { Thread.sleep(1200) } catch (_: Exception) {}
        if (waitAndTap(acc, listOf("Search", "Ask Meta AI or Search"), 5)) {
            try { Thread.sleep(400) } catch (_: Exception) {}
            acc.typeText(contactQuery, null, false)
            try { Thread.sleep(900) } catch (_: Exception) {}
            if (acc.tapByText(contactQuery)) {
                try { Thread.sleep(700) } catch (_: Exception) {}
                if (message.isNotEmpty()) {
                    acc.typeText(message, "Message", false)
                    waitAndTap(acc, listOf("Send"), 5)
                    return "Sent WhatsApp message to $contactQuery."
                }
                return "Opened WhatsApp chat with $contactQuery."
            }
        }
        return "Could not find '$contactQuery' on WhatsApp."
    }

    fun callContact(context: Context, contactQuery: String, videoCall: Boolean, speakerphone: Boolean): String {
        val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
        val acc = BaarishAccessibilityService.instance
            ?: return "Enable Finger Control (Accessibility) in Settings so I can tap WhatsApp's call button!"
        val matches = ContactTools.findMatches(context, contactQuery)
        if (matches.isEmpty()) return "No contact found matching '$contactQuery'."
        if (matches.size > 1) return "Multiple contacts matched: ${matches.take(4).joinToString(", ") { it.first }}. Ask which one."

        val (mName, num) = matches.first()
        val d = formatWaNumber(num)
        val uri = Uri.parse("whatsapp://send?phone=$d")
        ContactTools.safeStart(context, Intent(Intent.ACTION_VIEW, uri).apply { setPackage(pkg) })

        val btnTargets = if (videoCall) listOf("Video call") else listOf("Voice call", "Call")
        if (waitAndTap(acc, btnTargets, 10)) {
            try { Thread.sleep(600) } catch (_: Exception) {}
            acc.tapByText("Call") // In case WhatsApp shows confirmation dialog
            if (speakerphone) ContactTools.enableSpeakerAfterDial(context)
            return "${if (videoCall) "Video" else "Voice"} calling $mName on WhatsApp."
        }
        return "Opened $mName's WhatsApp chat, tap ${if (videoCall) "Video" else "Voice"} call."
    }

    fun viewStatus(context: Context, contactName: String, likeStatus: Boolean, replyText: String): String {
        val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
        val acc = BaarishAccessibilityService.instance
            ?: return "Enable Finger Control (Accessibility) in Settings so I can open and react to WhatsApp Status!"
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "Cannot open WhatsApp."
        ContactTools.safeStart(context, launch)
        try { Thread.sleep(1100) } catch (_: Exception) {}

        waitAndTap(acc, listOf("Updates", "Status"), 6)
        try { Thread.sleep(800) } catch (_: Exception) {}

        var opened = false
        if (contactName.isNotEmpty()) {
            opened = waitAndTap(acc, listOf(contactName), 5)
        } else {
            // Read screen and tap first status that isn't "My status"
            val scr = acc.readScreenSummary()
            val candidate = scr.lines().firstOrNull {
                it.startsWith("[") && !it.contains("My status", true) && !it.contains("Updates", true) &&
                    !it.contains("Chats", true) && !it.contains("Calls", true) && !it.contains("Communities", true) &&
                    !it.contains("Search", true) && !it.contains("More options", true) && !it.contains("Camera", true) &&
                    !it.contains("Add status", true) && it.contains("BTN \"")
            }
            if (candidate != null) {
                val id = candidate.substringAfter("[").substringBefore("]").toIntOrNull()
                if (id != null) opened = acc.tapById(id)
            }
        }
        if (!opened) return if (contactName.isNotEmpty()) "Could not find status from '$contactName'." else "Opened WhatsApp Updates. Tell me whose status to open!"

        try { Thread.sleep(900) } catch (_: Exception) {}
        val actionsDone = mutableListOf("Opened status")

        if (likeStatus) {
            if (!waitAndTap(acc, listOf("Like", "Heart", "React"), 3)) {
                acc.tapPercent(88f, 92f)
            }
            actionsDone.add("liked it")
        }
        if (replyText.isNotEmpty()) {
            if (waitAndTap(acc, listOf("Reply"), 4)) {
                try { Thread.sleep(450) } catch (_: Exception) {}
                acc.typeText(replyText, null, false)
                waitAndTap(acc, listOf("Send"), 5)
                actionsDone.add("commented '$replyText'")
            }
        }
        return actionsDone.joinToString(" and ") + "."
    }
}
