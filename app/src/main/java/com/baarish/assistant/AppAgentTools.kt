package com.baarish.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.view.KeyEvent

object AppAgentTools {

  fun youtubePro(context: Context, action: String, query: String): String {
    val acc = BaarishAccessibilityService.instance
    val act = action.lowercase().trim()

    if (act == "pause" || act == "resume" || (act == "play" && query.isBlank())) {
      val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
      am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
      am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
      return "Toggled YouTube playback."
    }
    if (act == "next") {
      val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
      am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT))
      am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT))
      return "Skipped to next video."
    }
    if (act == "skip_ad") {
      if (acc == null) return "Enable Finger Control in Settings to skip ads."
      return if (acc.tapByText("Skip")) "Skipped YouTube ad." else "No skip ad button visible right now."
    }
    if (act == "like") {
      if (acc == null) return "Enable Finger Control in Settings to like videos."
      return if (acc.tapByText("like this video") || acc.tapByText("Like")) "Liked the video." else "Like button not visible."
    }

    if (query.isBlank()) return ContactTools.launchApp(context, "youtube")

    val yt = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")).apply {
      setPackage("com.google.android.youtube")
    }
    ContactTools.safeStart(context, if (context.packageManager.resolveActivity(yt, 0) != null) yt else Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")))
    if (acc == null) return "Opened YouTube search for '$query'."

    try { Thread.sleep(1500) } catch (_: Exception) {}
    if (act == "search") return "Opened YouTube search for '$query'."

    val scr = acc.readScreenSummary()
    val ignore = listOf("search", "navigate up", "voice search", "filters", "more options", "home", "shorts", "subscriptions", "you", "cast", "clear", "explore")
    val videoItem = scr.lines().firstOrNull { line ->
      val yp = line.substringAfterLast(",").substringBefore("%)").toIntOrNull() ?: 50
      val low = line.lowercase()
      line.startsWith("[") && !line.contains("INPUT") && yp in 18..86 &&
        ignore.none { w -> low.contains("\"$w\"") || low.contains("\"$w ") } &&
        (low.contains("minute") || low.contains("second") || low.contains("hour") || low.contains("view") || low.contains("ago") || line.length > 32)
    }
    val id = videoItem?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
    if (id != null && acc.tapById(id)) return "Playing '$query' on YouTube."
    acc.tapPercent(50f, 34f)
    return "Playing top YouTube result for '$query'."
  }
  fun linkedinPro(context: Context, action: String, postText: String): String {
    val pm = context.packageManager
    val launch = pm.getLaunchIntentForPackage("com.linkedin.android")
      ?: pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .firstOrNull { it.loadLabel(pm).toString().lowercase().contains("linkedin") }
        ?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
      ?: return "LinkedIn app is not installed."

    val acc = BaarishAccessibilityService.instance
    ContactTools.safeStart(context, launch)
    if (acc == null) return "Opened LinkedIn. Enable Finger Control in Settings so I can manage it!"
    try { Thread.sleep(1500) } catch (_: Exception) {}

    return when (action.lowercase().trim()) {
      "notifications" -> {
        if (!acc.tapByText("Notifications")) acc.tapPercent(70f, 95f)
        try { Thread.sleep(1100) } catch (_: Exception) {}
        "LINKEDIN NOTIFICATIONS:\n${acc.readScreenSummary()}"
      }
      "messages" -> {
        if (!acc.tapByText("Messaging") && !acc.tapByText("Messages")) acc.tapPercent(90f, 7f)
        try { Thread.sleep(1100) } catch (_: Exception) {}
        "LINKEDIN MESSAGES:\n${acc.readScreenSummary()}"
      }
      "post", "draft" -> {
        if (!acc.tapByText("Start a post") && !acc.tapByText("Post")) acc.tapPercent(50f, 95f)
        try { Thread.sleep(1100) } catch (_: Exception) {}
        if (!acc.typeText(postText, null, false)) {
          acc.tapPercent(50f, 32f); try { Thread.sleep(300) } catch (_: Exception) {}; acc.typeText(postText, null, false)
        }
        try { Thread.sleep(500) } catch (_: Exception) {}
        if (action.equals("post", true)) {
          if (acc.tapByText("Post")) return "Published your LinkedIn post!"
          acc.tapPercent(88f, 7f); return "Published your LinkedIn post."
        } else {
          acc.pressNav("back"); try { Thread.sleep(500) } catch (_: Exception) {}
          acc.tapByText("Save"); return "Saved your LinkedIn post as draft."
        }
      }
      else -> "LINKEDIN HOME:\n${acc.readScreenSummary()}"
    }
  }
  fun neptunePro(context: Context, action: String, query: String): String {
    val act = action.lowercase().trim()
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (query.isBlank() && act in listOf("pause", "play", "resume", "next", "previous", "prev", "stop")) {
      val code = when (act) {
        "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
        else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
      }
      am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
      return "NepTune: $act executed."
    }

    val pm = context.packageManager
    val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    val nep = apps.firstOrNull {
      it.loadLabel(pm).toString().lowercase().contains("neptune") || it.activityInfo.packageName.lowercase().contains("neptune")
    } ?: return "NepTune music app not found on this phone."
    val pkg = nep.activityInfo.packageName
    val launch = pm.getLaunchIntentForPackage(pkg) ?: return "Cannot open NepTune."

    val acc = BaarishAccessibilityService.instance
    if (acc == null && query.isNotBlank()) {
      val si = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*"); putExtra(SearchManager.QUERY, query); setPackage(pkg)
      }
      if (pm.resolveActivity(si, 0) != null) { ContactTools.safeStart(context, si); return "Playing '$query' in NepTune." }
    }

    ContactTools.safeStart(context, launch)
    if (acc == null) return "Opened NepTune."
    try { Thread.sleep(1300) } catch (_: Exception) {}

    if (query.isNotBlank()) {
      if (!acc.tapByText("Search") && !acc.tapByText("Find")) acc.tapPercent(88f, 8f)
      try { Thread.sleep(550) } catch (_: Exception) {}
      acc.typeText(query, null, true)
      try { Thread.sleep(1000) } catch (_: Exception) {}
      val scr = acc.readScreenSummary()
      val songLine = scr.lines().firstOrNull {
        it.startsWith("[") && !it.contains("INPUT") && !it.contains("Search", true) && !it.contains("Back", true) &&
          it.contains("%)") && (it.substringAfterLast(",").substringBefore("%)").toIntOrNull() ?: 0) in 18..82
      }
      val id = songLine?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
      if (id != null && acc.tapById(id)) return "Playing '$query' in NepTune."
      if (acc.scrollAndTap(query, 1)) return "Playing '$query' in NepTune."
      return "Searched '$query' in NepTune."
    }

    return when (act) {
      "shuffle" -> { acc.scrollAndTap("Shuffle", 1); "Toggled Shuffle in NepTune." }
      "repeat" -> { acc.scrollAndTap("Repeat", 1); "Toggled Repeat in NepTune." }
      "favorite", "like" -> { if (!acc.tapByText("Like")) acc.tapByText("Favorite"); "Liked current track in NepTune." }
      "playlists" -> { acc.scrollAndTap("Playlists", 1); "Opened Playlists in NepTune." }
      else -> "Opened NepTune.\n${acc.readScreenSummary()}"
    }
  }

  fun spotifyPro(context: Context, action: String, query: String): String {
    val act = action.lowercase().trim()
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (query.isBlank() && act in listOf("pause", "play", "resume", "next", "previous", "prev", "stop")) {
      val code = when (act) {
        "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
        else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
      }
      am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
      return "Spotify: $act executed."
    }

    val pm = context.packageManager
    val pkg = if (pm.getLaunchIntentForPackage("com.spotify.music") != null) "com.spotify.music" else null
    if (pkg == null) return "Spotify app is not installed."

    if (query.isNotBlank()) {
      val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
        putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*"); putExtra(SearchManager.QUERY, query); setPackage(pkg)
      }
      if (pm.resolveActivity(playIntent, 0) != null) {
        ContactTools.safeStart(context, playIntent)
      } else {
        ContactTools.safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:${Uri.encode(query)}")).apply { setPackage(pkg) })
      }
      val acc = BaarishAccessibilityService.instance ?: return "Playing '$query' on Spotify."
      try { Thread.sleep(1700) } catch (_: Exception) {}
      if (acc.tapByText("Play")) return "Playing '$query' on Spotify."
      val scr = acc.readScreenSummary()
      val trackLine = scr.lines().firstOrNull { line ->
        val yp = line.substringAfterLast(",").substringBefore("%)").toIntOrNull() ?: 0
        line.startsWith("[") && yp in 22..80 && !line.contains("Search", true) && !line.contains("Home", true) && !line.contains("Library", true)
      }
      val id = trackLine?.substringAfter("[")?.substringBefore("]")?.toIntOrNull()
      if (id != null && acc.tapById(id)) return "Playing '$query' on Spotify."
      return "Opened Spotify for '$query'."
    }
    return ContactTools.launchApp(context, "spotify")
  }
}
  
  
