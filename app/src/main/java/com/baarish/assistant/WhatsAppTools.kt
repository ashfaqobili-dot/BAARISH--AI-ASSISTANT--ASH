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
      try { Thread.sleep(360) } catch (_: Exception) {}
      for (lbl in labels) { if (acc.tapByText(lbl)) return true }
    }
    return false
  }

  private fun openChat(context: Context, acc: BaarishAccessibilityService?, pkg: String, query: String, prefill: String = ""): Pair<Boolean, String> {
    val matches = ContactTools.findMatches(context, query)
    if (matches.isNotEmpty()) {
      val (mName, num) = matches.first()
      val d = formatWaNumber(num)
      val url = if (prefill.isNotEmpty()) "whatsapp://send?phone=$d&text=${Uri.encode(prefill)}" else "whatsapp://send?phone=$d"
      ContactTools.safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { setPackage(pkg) })
      return true to mName
    }
    if (acc == null) return false to query
    val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false to query
    ContactTools.safeStart(context, launch)
    try { Thread.sleep(1200) } catch (_: Exception) {}
    if (!waitAndTap(acc, listOf("Search", "Ask Meta AI or Search"), 5)) acc.tapPercent(80f, 7f)
    try { Thread.sleep(450) } catch (_: Exception) {}
    acc.typeText(query, null, false)
    try { Thread.sleep(1000) } catch (_: Exception) {}
    if (!acc.tapByText(query)) acc.tapPercent(45f, 22f)
    try { Thread.sleep(800) } catch (_: Exception) {}
    return true to query
  }

  fun sendMessage(context: Context, contactQuery: String, message: String): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance
    val (ok, name) = openChat(context, acc, pkg, contactQuery, message)
    if (!ok) return "Contact '$contactQuery' not found, and Finger Control is OFF."
    if (acc == null) return "Opened WhatsApp chat for $name."
    if (message.isBlank()) return "Opened WhatsApp chat with $name."
    if (waitAndTap(acc, listOf("Send"), 9)) return "Sent WhatsApp message to $name."
    val scr = acc.readScreenSummary()
    if (scr.contains("isn't on WhatsApp", true) || scr.contains("not on WhatsApp", true)) return "$name is not on WhatsApp."
    acc.typeText(message, "Message", false)
    if (waitAndTap(acc, listOf("Send"), 4)) return "Sent WhatsApp message to $name."
    return "Opened chat for $name. Say 'send' or check screen.\n$scr"
  }
  fun callContact(context: Context, contactQuery: String, videoCall: Boolean, speakerphone: Boolean): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance
      ?: return "Enable Finger Control in Settings so I can tap WhatsApp's call button!"
    val (ok, targetName) = openChat(context, acc, pkg, contactQuery)
    if (!ok) return "Could not open chat for '$contactQuery'."

    val btnTargets = if (videoCall) listOf("Video call", "Start video call") else listOf("Voice call", "Audio call", "Call")
    if (!waitAndTap(acc, btnTargets, 10)) acc.tapPercent(if (videoCall) 71f else 82f, 7f)
    try { Thread.sleep(600) } catch (_: Exception) {}
    acc.tapByText("Call"); acc.tapByText("Start")
    if (speakerphone) ContactTools.enableSpeakerAfterDial(context)
    return "${if (videoCall) "Video" else "Voice"} calling $targetName on WhatsApp."
  }

  fun viewStatus(context: Context, contactName: String, likeStatus: Boolean, replyText: String): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to open WhatsApp Status!"
    val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "Cannot open WhatsApp."
    ContactTools.safeStart(context, launch)
    try { Thread.sleep(1200) } catch (_: Exception) {}
    if (!waitAndTap(acc, listOf("Updates", "Status"), 6)) acc.tapPercent(38f, 94f)
    try { Thread.sleep(900) } catch (_: Exception) {}

    var opened = false
    if (contactName.isNotEmpty()) {
      opened = waitAndTap(acc, listOf(contactName), 4) || acc.scrollAndTap(contactName, 2)
    } else {
      val scr = acc.readScreenSummary()
      val candidate = scr.lines().firstOrNull {
        it.startsWith("[") && !it.contains("My status", true) && !it.contains("Updates", true) &&
          !it.contains("Chats", true) && !it.contains("Calls", true) && !it.contains("Communities", true) &&
          !it.contains("Search", true) && !it.contains("More options", true) && !it.contains("Camera", true) &&
          !it.contains("Add status", true) && !it.contains("Text", true) && it.contains("BTN \"")
      }
      val id = candidate?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
      if (id != null) opened = acc.tapById(id)
    }
    if (!opened) return if (contactName.isNotEmpty()) "Could not find status from '$contactName'." else "Opened WhatsApp Updates.\n${acc.readScreenSummary()}"

    try { Thread.sleep(900) } catch (_: Exception) {}
    val done = mutableListOf("Opened status")
    if (likeStatus) {
      if (!waitAndTap(acc, listOf("Like", "Heart", "React"), 3)) {
        val scr = acc.readScreenSummary()
        val heartLine = scr.lines().firstOrNull { line ->
          val yp = line.substringAfterLast(",").substringBefore("%)").toIntOrNull() ?: 0
          val xp = line.substringAfter("@(").substringBefore("%").toIntOrNull() ?: 0
          line.startsWith("[") && yp in 84..96 && xp in 78..96
        }
        val id = heartLine?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
        if (id != null) acc.tapById(id) else acc.tapPercent(88f, 92f)
      }
      done.add("liked it")
    }
    if (replyText.isNotEmpty() && waitAndTap(acc, listOf("Reply"), 4)) {
      try { Thread.sleep(450) } catch (_: Exception) {}
      acc.typeText(replyText, null, false)
      if (!waitAndTap(acc, listOf("Send"), 5)) acc.tapPercent(92f, 93f)
      done.add("replied '$replyText'")
    }
    return done.joinToString(" and ") + ".\n${acc.readScreenSummary()}"
  }
  fun uploadStatus(context: Context, mode: String, content: String, confirmPost: Boolean): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control in Settings so I can upload WhatsApp Status!"
    val m = mode.lowercase().trim()
    if (m.isEmpty() || m == "ask") {
      return "ASK USER STEP-BY-STEP: Ask if they want a Text status or a Photo/Video status, and what text or caption to add."
    }

    val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "Cannot open WhatsApp."
    ContactTools.safeStart(context, launch)
    try { Thread.sleep(1200) } catch (_: Exception) {}
    if (!waitAndTap(acc, listOf("Updates", "Status"), 6)) acc.tapPercent(38f, 94f)
    try { Thread.sleep(900) } catch (_: Exception) {}

    if (m == "text") {
      if (content.isBlank()) return "ASK USER: Ask what text they want on their WhatsApp status."
      if (!waitAndTap(acc, listOf("Text", "New text status", "Type a status"), 5)) acc.tapPercent(91f, 79f)
      try { Thread.sleep(700) } catch (_: Exception) {}
      acc.typeText(content, null, false)
      try { Thread.sleep(500) } catch (_: Exception) {}
      return if (confirmPost) {
        if (!waitAndTap(acc, listOf("Send", "Post"), 5)) acc.tapPercent(91f, 92f)
        "Posted your WhatsApp text status: '$content'."
      } else "Prepared your WhatsApp text status: '$content'. Ask the user if they want to post it now."
    }

    if (!waitAndTap(acc, listOf("Add status", "My status", "Camera"), 5)) acc.tapPercent(91f, 89f)
    try { Thread.sleep(1000) } catch (_: Exception) {}
    return "STATUS MEDIA SCREEN (guide user step-by-step to pick photo/video and caption):\n${acc.readScreenSummary()}"
  }

  fun readChats(context: Context, targetChat: String): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to read WhatsApp chats."
    if (targetChat.isNotBlank()) {
      openChat(context, acc, pkg, targetChat)
      try { Thread.sleep(800) } catch (_: Exception) {}
      return "WHATSAPP CHAT ($targetChat) — summarize key points for the user:\n${acc.readScreenSummary()}"
    }
    val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "Cannot open WhatsApp."
    ContactTools.safeStart(context, launch)
    try { Thread.sleep(1200) } catch (_: Exception) {}
    acc.tapByText("Chats")
    try { Thread.sleep(600) } catch (_: Exception) {}
    return "WHATSAPP CHATS — summarize unread chats and groups:\n${acc.readScreenSummary()}"
  }

  fun unreadDigest(context: Context, includeCalls: Boolean = true): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to check unread WhatsApp messages."
    val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return "Cannot open WhatsApp."
    ContactTools.safeStart(context, launch)
    try { Thread.sleep(1200) } catch (_: Exception) {}
    acc.tapByText("Chats")
    try { Thread.sleep(400) } catch (_: Exception) {}
    acc.tapByText("Unread")
    try { Thread.sleep(700) } catch (_: Exception) {}
    val unreadScr = acc.readScreenSummary()
    if (!includeCalls) return "WHATSAPP UNREAD CHATS:\n$unreadScr"
    acc.tapByText("Calls")
    try { Thread.sleep(700) } catch (_: Exception) {}
    val callsScr = acc.readScreenSummary()
    return "WHATSAPP UNREADS:\n$unreadScr\n\nRECENT CALLS:\n$callsScr"
  }
  fun searchInChat(context: Context, contactQuery: String, keyword: String): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to search inside chats."
    openChat(context, acc, pkg, contactQuery)
    try { Thread.sleep(800) } catch (_: Exception) {}
    if (!waitAndTap(acc, listOf("More options"), 4)) acc.tapPercent(95f, 7f)
    try { Thread.sleep(450) } catch (_: Exception) {}
    acc.tapByText("Search")
    try { Thread.sleep(500) } catch (_: Exception) {}
    acc.typeText(keyword, null, true)
    try { Thread.sleep(900) } catch (_: Exception) {}
    return "CHAT SEARCH RESULTS for '$keyword' in $contactQuery:\n${acc.readScreenSummary()}"
  }

  fun sendLocation(context: Context, contactQuery: String, liveMinutes: Int = 0): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to share location on WhatsApp."
    openChat(context, acc, pkg, contactQuery)
    try { Thread.sleep(800) } catch (_: Exception) {}
    if (!waitAndTap(acc, listOf("Attach", "Attach media"), 4)) acc.tapPercent(75f, 93f)
    try { Thread.sleep(600) } catch (_: Exception) {}
    if (!waitAndTap(acc, listOf("Location"), 4)) return "Could not open Location menu.\n${acc.readScreenSummary()}"
    try { Thread.sleep(1300) } catch (_: Exception) {}
    if (liveMinutes > 0) {
      if (acc.tapByText("Share live location")) {
        try { Thread.sleep(600) } catch (_: Exception) {}
        val dur = when { liveMinutes >= 240 -> "8 hours"; liveMinutes >= 45 -> "1 hour"; else -> "15 minutes" }
        acc.tapByText(dur)
        try { Thread.sleep(400) } catch (_: Exception) {}
        if (!waitAndTap(acc, listOf("Send"), 4)) acc.tapPercent(91f, 92f)
        return "Shared live location ($dur) with $contactQuery on WhatsApp."
      }
    }
    if (acc.tapByText("Send your current location")) return "Sent your current location to $contactQuery on WhatsApp."
    return "LOCATION SCREEN:\n${acc.readScreenSummary()}"
  }

  fun saveCurrentNumber(context: Context, contactName: String): String {
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to read the phone number from screen."
    val scr = acc.readScreenSummary()
    val match = Regex("\\+?\\d[\\d\\s\\-]{7,15}\\d").find(scr)
      ?: return "No phone number found on the current screen. Ask the user for the phone number."
    val digits = match.value.replace(Regex("[^0-9+]"), "")
    return ContactTools.saveContact(context, contactName, digits)
  }

  fun groupAction(context: Context, groupQuery: String, action: String, extra: String = ""): String {
    val pkg = findWaPackage(context) ?: return "WhatsApp is not installed."
    val acc = BaarishAccessibilityService.instance ?: return "Enable Finger Control to manage groups."
    openChat(context, acc, pkg, groupQuery)
    try { Thread.sleep(800) } catch (_: Exception) {}
    val act = action.lowercase().trim()
    if (act == "mute") {
      if (!waitAndTap(acc, listOf("More options"), 4)) acc.tapPercent(95f, 7f)
      try { Thread.sleep(450) } catch (_: Exception) {}
      if (!acc.tapByText("Mute notifications")) return "Mute option not found.\n${acc.readScreenSummary()}"
      try { Thread.sleep(500) } catch (_: Exception) {}
      val dur = when { extra.contains("always", true) -> "Always"; extra.contains("week", true) -> "1 week"; else -> "8 hours" }
      acc.tapByText(dur); acc.tapByText("OK")
      return "Muted '$groupQuery' for $dur."
    }
    if (act == "react") {
      acc.tapPercent(50f, 76f, longPress = true)
      try { Thread.sleep(450) } catch (_: Exception) {}
      val emoji = extra.ifBlank { "❤️" }
      if (!acc.tapByText(emoji)) acc.tapPercent(22f, 66f)
      return "Reacted $emoji to the last message in '$groupQuery'."
    }
    return "Opened '$groupQuery'.\n${acc.readScreenSummary()}"
  }
}
