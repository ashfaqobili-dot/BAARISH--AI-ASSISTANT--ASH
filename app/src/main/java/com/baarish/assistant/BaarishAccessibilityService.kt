package com.baarish.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max

class BaarishAccessibilityService : AccessibilityService() {

  companion object {
    @Volatile var instance: BaarishAccessibilityService? = null
  }

  private data class NodeSlot(val cx: Int, val cy: Int, val node: AccessibilityNodeInfo)
  private val interactiveSlots = mutableListOf<NodeSlot>()
  private val shotExecutor = Executors.newSingleThreadExecutor()
  private var lastFocusBlockTs = 0L
  private val distractingPkgs = setOf(
    "com.instagram.android", "com.google.android.youtube",
    "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.snapchat.android"
  )

  override fun onServiceConnected() { super.onServiceConnected(); instance = this }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    val pkg = event?.packageName?.toString() ?: return
    if (pkg in distractingPkgs && UniqueTools.isFocusActive(this)) {
      val now = System.currentTimeMillis()
      if (now - lastFocusBlockTs > 6000L) {
        lastFocusBlockTs = now
        performGlobalAction(GLOBAL_ACTION_HOME)
        Handler(Looper.getMainLooper()).post {
          Toast.makeText(this, "📚 Study Mode is active! Back to focus.", Toast.LENGTH_SHORT).show()
        }
      }
    }
  }

  override fun onInterrupt() {}
  override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }

  @Synchronized
  fun readScreenSummary(): String {
    val root = rootInActiveWindow ?: return "Cannot read screen right now."
    val dm = resources.displayMetrics
    val w = dm.widthPixels.coerceAtLeast(1); val h = dm.heightPixels.coerceAtLeast(1)
    val pkg = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: "unknown"
    val lines = mutableListOf("APP: $pkg")
    val seen = HashSet<String>()
    interactiveSlots.clear()
    collectNodes(root, w, h, lines, seen)
    if (lines.size <= 1) return "APP: $pkg\nScreen appears empty."
    val res = lines.joinToString("\n")
    return if (res.length > 2800) res.substring(0, 2800) + "\n...(truncated)" else res
  }

  private fun collectNodes(n: AccessibilityNodeInfo?, w: Int, h: Int, out: MutableList<String>, seen: HashSet<String>) {
    if (n == null || out.size >= 70) return
    val r = Rect(); n.getBoundsInScreen(r)
    val onScreen = r.width() > 8 && r.height() > 8 && r.centerX() in 0..w && r.centerY() in 0..h
    val ownLabel = n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
      ?: n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
      ?: n.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    val xp = ((r.centerX() * 100f) / w).toInt().coerceIn(1, 99)
    val yp = ((r.centerY() * 100f) / h).toInt().coerceIn(1, 99)

    if (n.isEditable && onScreen) {
      interactiveSlots.add(NodeSlot(r.centerX(), r.centerY(), n))
      val id = interactiveSlots.size
      out.add("[$id] INPUT \"${ownLabel ?: "text box"}\" @($xp%,$yp%)")
    } else if ((n.isClickable || n.isCheckable) && onScreen) {
      val label = ownLabel ?: gatherChildText(n) ?: if (n.isCheckable) findSiblingLabel(n) else null
      val checkState = gatherChildCheckState(n)
      val state = if (checkState != null) (if (checkState) " [ON]" else " [OFF]") else ""
      val key = "${label ?: "ICON"}@$xp,$yp"
      if (seen.add(key)) {
        interactiveSlots.add(NodeSlot(r.centerX(), r.centerY(), n))
        val id = interactiveSlots.size
        out.add("[$id] ${if (label != null) "BTN \"$label\"$state" else "ICON$state"} @($xp%,$yp%)")
        if (ownLabel == null && label != null) seen.add("TXT:$label")
      }
    } else if (ownLabel != null && onScreen && seen.add("TXT:$ownLabel")) {
      out.add(ownLabel)
    }
    for (i in 0 until n.childCount) collectNodes(n.getChild(i), w, h, out, seen)
  }

  private fun gatherChildCheckState(n: AccessibilityNodeInfo): Boolean? {
    if (n.isCheckable) return n.isChecked
    fun walk(cur: AccessibilityNodeInfo?, depth: Int): Boolean? {
      if (cur == null || depth > 4) return null
      if (cur.isCheckable) return cur.isChecked
      for (i in 0 until cur.childCount) {
        val res = walk(cur.getChild(i), depth + 1)
        if (res != null) return res
      }
      return null
    }
    for (i in 0 until n.childCount) {
      val res = walk(n.getChild(i), 1)
      if (res != null) return res
    }
    return null
  }

  private fun findSiblingLabel(n: AccessibilityNodeInfo): String? {
    val p1 = n.parent ?: return null
    gatherChildText(p1)?.let { return it }
    val p2 = p1.parent ?: return null
    return gatherChildText(p2)
  }

  private fun gatherChildText(n: AccessibilityNodeInfo): String? {
    val parts = mutableListOf<String>()
    fun walk(cur: AccessibilityNodeInfo?, depth: Int) {
      if (cur == null || depth > 3 || parts.size >= 3) return
      val t = cur.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: cur.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
      if (t != null && t !in parts) parts.add(t.take(40))
      for (i in 0 until cur.childCount) walk(cur.getChild(i), depth + 1)
    }
    for (i in 0 until n.childCount) walk(n.getChild(i), 1)
    return if (parts.isEmpty()) null else parts.joinToString(" · ").take(90)
  }
  fun captureScreenBase64(): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    var result: String? = null
    val latch = CountDownLatch(1)
    try {
      takeScreenshot(Display.DEFAULT_DISPLAY, shotExecutor, object : TakeScreenshotCallback {
        override fun onSuccess(screenshot: ScreenshotResult) {
          try {
            val hw = screenshot.hardwareBuffer
            val raw = Bitmap.wrapHardwareBuffer(hw, screenshot.colorSpace)
            hw.close()
            val soft = raw?.copy(Bitmap.Config.ARGB_8888, false)
            raw?.recycle()
            if (soft != null) {
              val maxDim = max(soft.width, soft.height)
              val bmp = if (maxDim > 1024) {
                val s = 1024f / maxDim
                Bitmap.createScaledBitmap(soft, (soft.width * s).toInt().coerceAtLeast(1), (soft.height * s).toInt().coerceAtLeast(1), true)
              } else soft
              val out = ByteArrayOutputStream()
              bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
              if (bmp != soft) bmp.recycle()
              soft.recycle()
              result = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
          } catch (_: Exception) {} finally { latch.countDown() }
        }
        override fun onFailure(errorCode: Int) { latch.countDown() }
      })
      latch.await(3, TimeUnit.SECONDS)
    } catch (_: Exception) {}
    return result
  }
  @Synchronized
  fun tapById(id: Int): Boolean {
    val idx = id - 1
    if (idx !in interactiveSlots.indices) return false
    val slot = interactiveSlots[idx]
    if (slot.node.isClickable && slot.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
    return tapPixel(slot.cx.toFloat(), slot.cy.toFloat(), 60L)
  }

  fun tapByText(query: String): Boolean {
    val root = rootInActiveWindow ?: return false
    val dm = resources.displayMetrics
    val w = dm.widthPixels.coerceAtLeast(1); val h = dm.heightPixels.coerceAtLeast(1)
    val q = query.trim().lowercase()
    if (q.isEmpty()) return false
    val exact = mutableListOf<AccessibilityNodeInfo>(); val partial = mutableListOf<AccessibilityNodeInfo>()
    findNodes(root, q, exact, partial)
    for (node in (exact + partial)) {
      val r = Rect(); node.getBoundsInScreen(r)
      if (r.width() <= 4 || r.height() <= 4 || r.centerX() !in 0..w || r.centerY() !in 0..h) continue
      var cur: AccessibilityNodeInfo? = node; var d = 0
      while (cur != null && d < 5) {
        if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        cur = cur.parent; d++
      }
      return tapPixel(r.centerX().toFloat(), r.centerY().toFloat(), 60L)
    }
    return false
  }

  fun scrollAndTap(query: String, maxScrolls: Int = 3): Boolean {
    if (tapByText(query)) return true
    for (i in 0 until maxScrolls) {
      if (!scrollScreen("down")) break
      try { Thread.sleep(550) } catch (_: Exception) {}
      if (tapByText(query)) return true
    }
    return false
  }

  private fun findNodes(n: AccessibilityNodeInfo?, q: String, exact: MutableList<AccessibilityNodeInfo>, part: MutableList<AccessibilityNodeInfo>) {
    if (n == null) return
    val t = n.text?.toString()?.trim()?.lowercase() ?: ""
    val d = n.contentDescription?.toString()?.trim()?.lowercase() ?: ""
    val h = n.hintText?.toString()?.trim()?.lowercase() ?: ""
    if (t == q || d == q || h == q) exact.add(n)
    else if ((t.isNotEmpty() && t.contains(q)) || (d.isNotEmpty() && d.contains(q)) || (h.isNotEmpty() && h.contains(q))) part.add(n)
    for (i in 0 until n.childCount) findNodes(n.getChild(i), q, exact, part)
  }

  fun typeText(text: String, fieldHint: String?, submit: Boolean = false): Boolean {
    var root = rootInActiveWindow ?: return false
    var edits = mutableListOf<AccessibilityNodeInfo>()
    findEditables(root, edits)
    if (edits.isEmpty()) {
      val hint = fieldHint?.trim().orEmpty()
      val tapped = (hint.isNotEmpty() && tapByText(hint)) || tapByText("Search") || tapByText("Type")
      if (tapped) {
        try { Thread.sleep(550) } catch (_: Exception) {}
        root = rootInActiveWindow ?: return false
        edits = mutableListOf()
        findEditables(root, edits)
      }
    }
    if (edits.isEmpty()) return false
    val h = fieldHint?.trim()?.lowercase() ?: ""
    val target = (if (h.isNotEmpty()) edits.firstOrNull {
      it.hintText?.toString()?.lowercase()?.contains(h) == true || it.text?.toString()?.lowercase()?.contains(h) == true || it.contentDescription?.toString()?.lowercase()?.contains(h) == true
    } else null) ?: edits.firstOrNull { it.isFocused } ?: edits.first()

    val r = Rect(); target.getBoundsInScreen(r)
    if (r.width() > 4 && r.height() > 4) tapPixel(r.centerX().toFloat(), r.centerY().toFloat(), 40L)
    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })
    if (ok && submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      try { Thread.sleep(250) } catch (_: Exception) {}
      target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }
    return ok
  }

  private fun findEditables(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
    if (n == null) return
    if (n.isEditable) out.add(n)
    for (i in 0 until n.childCount) findEditables(n.getChild(i), out)
  }
  fun scrollScreen(dir: String): Boolean {
    val root = rootInActiveWindow ?: return false
    val s = findScrollable(root)
    if (s != null) {
      val act = if (dir.lowercase() in listOf("up", "back", "backward", "left")) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
      if (s.performAction(act)) return true
    }
    return swipeGesture(dir)
  }

  private fun findScrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
    if (n == null) return null
    if (n.isScrollable) return n
    for (i in 0 until n.childCount) { val f = findScrollable(n.getChild(i)); if (f != null) return f }
    return null
  }

  fun swipeGesture(direction: String): Boolean {
    val dm = resources.displayMetrics
    val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
    val cx = w * 0.5f; val cy = h * 0.5f
    val path = Path()
    when (direction.lowercase()) {
      "down" -> { path.moveTo(cx, h * 0.30f); path.lineTo(cx, h * 0.78f) }
      "left" -> { path.moveTo(w * 0.85f, cy); path.lineTo(w * 0.15f, cy) }
      "right" -> { path.moveTo(w * 0.15f, cy); path.lineTo(w * 0.85f, cy) }
      else -> { path.moveTo(cx, h * 0.78f); path.lineTo(cx, h * 0.24f) }
    }
    return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, 320L)).build(), null, null)
  }

  fun tapPercent(xPercent: Float, yPercent: Float, longPress: Boolean = false, doubleTap: Boolean = false): Boolean {
    val dm = resources.displayMetrics
    val x = (xPercent.coerceIn(1f, 99f) / 100f) * dm.widthPixels
    val y = (yPercent.coerceIn(1f, 99f) / 100f) * dm.heightPixels
    if (doubleTap) {
      tapPixel(x, y, 45L)
      try { Thread.sleep(100) } catch (_: Exception) {}
      return tapPixel(x, y, 45L)
    }
    return tapPixel(x, y, if (longPress) 750L else 60L)
  }

  private fun tapPixel(x: Float, y: Float, durationMs: Long): Boolean {
    val path = Path().apply { moveTo(x, y) }
    return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs)).build(), null, null)
  }

  fun pressNav(action: String): Boolean {
    return when (action.lowercase()) {
      "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
      "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
      "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
      "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
      "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) else false
      else -> performGlobalAction(GLOBAL_ACTION_BACK)
    }
  }
}
  
  
