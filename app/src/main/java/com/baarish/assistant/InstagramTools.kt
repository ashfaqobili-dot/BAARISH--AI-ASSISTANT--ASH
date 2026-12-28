package com.baarish.assistant

import android.content.Context
import android.content.Intent

object InstagramTools {

  private fun launchInsta(context: Context): Intent? {
    val pm = context.packageManager
    pm.getLaunchIntentForPackage("com.instagram.android")?.let { return it }
    val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains("instagram") } ?: return null
    return pm.getLaunchIntentForPackage(match.activityInfo.packageName)
  }

  private fun waitTap(acc: BaarishAccessibilityService, labels: List<String>, tries: Int = 8): Boolean {
    for (i in 0 until tries) {
      try { Thread.sleep(360) } catch (_: Exception) {}
      for (l in labels) { if (acc.tapByText(l)) return true }
    }
    return false
  }

  fun handle(context: Context, action: String, target: String = "", text: String = "", count: Int = 1, confirm: Boolean = false): String {
    val act = action.lowercase().trim()
    return when {
      act.startsWith("reels") -> reels(context, act.removePrefix("reels_").removePrefix("reels"), count, text)
      act.startsWith("dm") -> dm(context, act.removePrefix("dm_").removePrefix("dm"), target, text)
      else -> social(context, act, target, text, confirm)
    }
  }

  fun reels(context: Context, action: String, count: Int = 1, extra: String = ""): String {
    val acc = BaarishAccessibilityService.instance
    val launch = launchInsta(context) ?: return "Instagram is not installed."
    val act = action.lowercase().trim().ifEmpty { "open" }
    if (acc == null) { ContactTools.safeStart(context, launch); return "Opened Instagram. Enable Finger Control so I can control Reels!" }

    val scrNow = acc.readScreenSummary()
    if (!scrNow.startsWith("APP: com.instagram.android")) {
      ContactTools.safeStart(context, launch)
      try { Thread.sleep(1400) } catch (_: Exception) {}
    }

    if (act in listOf("open", "watch", "start")) {
      if (!waitTap(acc, listOf("Reels"), 4)) acc.tapPercent(70f, 95f)
      try { Thread.sleep(900) } catch (_: Exception) {}
      return "Opened Instagram Reels.\n${acc.readScreenSummary()}"
    }
    if (act in listOf("next", "scroll", "down")) {
      val steps = count.coerceIn(1, 5)
      for (i in 0 until steps) { acc.swipeGesture("up"); try { Thread.sleep(850) } catch (_: Exception) {} }
      return "Scrolled $steps Reel(s).\n${acc.readScreenSummary()}"
    }
    if (act in listOf("prev", "previous", "up", "back")) {
      acc.swipeGesture("down"); try { Thread.sleep(850) } catch (_: Exception) {}
      return "Went back to previous Reel.\n${acc.readScreenSummary()}"
    }
    if (act == "like") {
      if (!acc.tapByText("Like")) acc.tapPercent(50f, 50f, longPress = false, doubleTap = true)
      return "Liked the Reel."
    }
    if (act in listOf("save", "bookmark")) {
      if (acc.tapByText("Save") || acc.tapByText("Bookmark") || acc.tapByText("Add to saved")) return "Saved the Reel."
      if (acc.tapByText("More") || acc.tapByText("More options")) {
        try { Thread.sleep(500) } catch (_: Exception) {}
        if (acc.tapByText("Save")) return "Saved the Reel."
      }
      return "Could not find Save button.\n${acc.readScreenSummary()}"
    }
    if (act == "comment") {
      if (!waitTap(acc, listOf("Comment", "Comments"), 4)) acc.tapPercent(91f, 70f)
      try { Thread.sleep(700) } catch (_: Exception) {}
      if (extra.isBlank()) return "Opened Reel comments. Ask user what comment to post.\n${acc.readScreenSummary()}"
      acc.typeText(extra, "Add a comment", false)
      try { Thread.sleep(400) } catch (_: Exception) {}
      if (!waitTap(acc, listOf("Post", "Send"), 4)) acc.tapPercent(90f, 92f)
      return "Commented on Reel: '$extra'."
    }
    if (act == "share") {
      if (!waitTap(acc, listOf("Share", "Send"), 4)) acc.tapPercent(91f, 77f)
      try { Thread.sleep(800) } catch (_: Exception) {}
      return "REEL SHARE MENU (pick person or copy link):\n${acc.readScreenSummary()}"
    }
    return "CURRENT REEL:\n${acc.readScreenSummary()}"
  }
  fun dm(context: Context, action: String, username: String = "", message: String = ""): String {
    val acc = BaarishAccessibilityService.instance
    val launch = launchInsta(context) ?: return "Instagram is not installed."
    if (acc == null) { ContactTools.safeStart(context, launch); return "Opened Instagram. Enable Finger Control for DMs!" }

    val act = action.lowercase().trim().ifEmpty { "inbox" }
    val scrNow = acc.readScreenSummary()
    if (!scrNow.startsWith("APP: com.instagram.android")) {
      ContactTools.safeStart(context, launch)
      try { Thread.sleep(1400) } catch (_: Exception) {}
    }

    val alreadyInChat = scrNow.contains("Message...", true) && username.isBlank()
    if (!alreadyInChat) {
      if (!scrNow.contains("Search", true) || scrNow.contains("Reels", true)) {
        if (!waitTap(acc, listOf("Messages", "Direct", "Messenger", "No unread messages"), 3)) {
          acc.tapByText("Home")
          try { Thread.sleep(600) } catch (_: Exception) {}
          if (!waitTap(acc, listOf("Messages", "Direct", "Messenger"), 3)) acc.tapPercent(91f, 7f)
        }
        try { Thread.sleep(1000) } catch (_: Exception) {}
      }

      if (act in listOf("inbox", "unread", "check") && username.isBlank()) {
        return "INSTAGRAM DMs (summarize unread messages for user):\n${acc.readScreenSummary()}"
      }

      if (username.isNotBlank()) {
        if (!acc.tapByText(username)) {
          if (waitTap(acc, listOf("Search"), 4)) {
            try { Thread.sleep(450) } catch (_: Exception) {}
            acc.typeText(username, null, false)
            try { Thread.sleep(1100) } catch (_: Exception) {}
            if (!acc.tapByText(username)) acc.tapPercent(45f, 24f)
            try { Thread.sleep(900) } catch (_: Exception) {}
          }
        } else {
          try { Thread.sleep(800) } catch (_: Exception) {}
        }
      }
    }

    if (act in listOf("send", "reply") && message.isNotBlank()) {
      acc.typeText(message, "Message", false)
      try { Thread.sleep(450) } catch (_: Exception) {}
      if (waitTap(acc, listOf("Send"), 5)) return "Sent Instagram DM to ${username.ifBlank { "chat" }}: '$message'."
      return "Typed DM '$message'. Check screen:\n${acc.readScreenSummary()}"
    }
    return "INSTAGRAM DM CHAT (${username.ifBlank { "current" }}) — summarize messages:\n${acc.readScreenSummary()}"
  }
  fun social(context: Context, action: String, target: String = "", caption: String = "", confirmPost: Boolean = false): String {
    val acc = BaarishAccessibilityService.instance
    val launch = launchInsta(context) ?: return "Instagram is not installed."
    if (acc == null) { ContactTools.safeStart(context, launch); return "Opened Instagram. Enable Finger Control so I can control it!" }

    val scrNow = acc.readScreenSummary()
    if (!scrNow.startsWith("APP: com.instagram.android")) {
      ContactTools.safeStart(context, launch)
      try { Thread.sleep(1400) } catch (_: Exception) {}
    }

    return when (action.lowercase().trim()) {
      "feed", "home" -> {
        acc.tapByText("Home"); try { Thread.sleep(800) } catch (_: Exception) {}
        "INSTAGRAM FEED:\n${acc.readScreenSummary()}"
      }
      "like_post" -> {
        if (!acc.tapByText("Like")) acc.tapPercent(50f, 48f, longPress = false, doubleTap = true)
        "Liked the post."
      }
      "story", "view_story" -> {
        acc.tapByText("Home"); try { Thread.sleep(700) } catch (_: Exception) {}
        if (target.isNotBlank()) { if (!acc.tapByText(target)) return "Story for '$target' not visible.\n${acc.readScreenSummary()}" }
        else acc.tapPercent(28f, 18f)
        try { Thread.sleep(900) } catch (_: Exception) {}
        "INSTAGRAM STORY:\n${acc.readScreenSummary()}"
      }
      "story_like" -> { if (!acc.tapByText("Like")) acc.tapPercent(84f, 93f); "Liked the story." }
      "story_next" -> { acc.tapPercent(88f, 50f); try { Thread.sleep(600) } catch (_: Exception) {}; "Next story.\n${acc.readScreenSummary()}" }
      "notifications", "activity" -> {
        if (!waitTap(acc, listOf("Notifications", "Activity"), 4)) acc.tapPercent(82f, 7f)
        try { Thread.sleep(1000) } catch (_: Exception) {}
        "INSTAGRAM NOTIFICATIONS:\n${acc.readScreenSummary()}"
      }
      "search", "profile", "follow" -> {
        if (action == "profile" && target.isBlank()) {
          if (!waitTap(acc, listOf("Profile"), 4)) acc.tapPercent(90f, 95f)
          try { Thread.sleep(900) } catch (_: Exception) {}
          return "YOUR INSTAGRAM PROFILE:\n${acc.readScreenSummary()}"
        }
        if (!waitTap(acc, listOf("Search and explore", "Search"), 4)) acc.tapPercent(30f, 95f)
        try { Thread.sleep(700) } catch (_: Exception) {}
        acc.typeText(target, "Search", true)
        try { Thread.sleep(1100) } catch (_: Exception) {}
        if (action == "search") return "INSTAGRAM SEARCH ($target):\n${acc.readScreenSummary()}"
        if (!acc.tapByText(target)) acc.tapPercent(45f, 26f)
        try { Thread.sleep(1000) } catch (_: Exception) {}
        if (action == "follow" && (acc.tapByText("Follow") || acc.tapByText("Follow Back"))) return "Followed $target on Instagram."
        "INSTAGRAM PROFILE ($target):\n${acc.readScreenSummary()}"
      }
      "upload" -> {
        if (!waitTap(acc, listOf("Create"), 4)) acc.tapPercent(50f, 95f)
        try { Thread.sleep(900) } catch (_: Exception) {}
        if (target.isNotBlank()) acc.tapByText(target)
        if (caption.isNotBlank() && confirmPost) {
          acc.typeText(caption, "Write a caption", false)
          try { Thread.sleep(400) } catch (_: Exception) {}
          if (acc.tapByText("Share")) return "Posted on Instagram!"
        }
        "INSTAGRAM CREATE SCREEN (guide user step-by-step to pick media & caption):\n${acc.readScreenSummary()}"
      }
      else -> "Opened Instagram.\n${acc.readScreenSummary()}"
    }
  }
}
