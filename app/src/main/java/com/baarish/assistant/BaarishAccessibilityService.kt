package com.baarish.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class BaarishAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: BaarishAccessibilityService? = null
    }

    private val interactiveCenters = mutableListOf<Pair<Int, Int>>()

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    fun readScreenSummary(): String {
        val root = rootInActiveWindow ?: return "Cannot read screen right now."
        val dm = resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(1); val h = dm.heightPixels.coerceAtLeast(1)
        val lines = mutableListOf<String>()
        val seen = HashSet<String>()
        interactiveCenters.clear()
        collectNodes(root, w, h, lines, seen)
        if (lines.isEmpty()) return "Screen appears empty."
        val res = lines.joinToString("\n")
        return if (res.length > 2800) res.substring(0, 2800) + "\n...(truncated)" else res
    }

    private fun collectNodes(n: AccessibilityNodeInfo?, w: Int, h: Int, out: MutableList<String>, seen: HashSet<String>) {
        if (n == null || out.size >= 70) return
        val label = n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: n.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val r = Rect(); n.getBoundsInScreen(r)
        val xp = ((r.centerX() * 100f) / w).toInt().coerceIn(1, 99)
        val yp = ((r.centerY() * 100f) / h).toInt().coerceIn(1, 99)
        val clickable = n.isClickable || isClickableChain(n)

        if (n.isEditable && r.width() > 10 && r.height() > 10) {
            interactiveCenters.add(r.centerX() to r.centerY())
            val id = interactiveCenters.size
            out.add("[$id] INPUT \"${label ?: "text box"}\" @($xp%,$yp%)")
        } else if (clickable && r.width() > 12 && r.height() > 12 && r.centerX() in 0..w && r.centerY() in 0..h) {
            val state = if (n.isCheckable) (if (n.isChecked) " [ON]" else " [OFF]") else ""
            val key = "${label ?: "ICON"}@$xp,$yp"
            if (seen.add(key)) {
                interactiveCenters.add(r.centerX() to r.centerY())
                val id = interactiveCenters.size
                out.add("[$id] ${if (label != null) "BTN \"$label\"$state" else "ICON$state"} @($xp%,$yp%)")
            }
        } else if (label != null && seen.add("TXT:$label")) {
            out.add(label)
        }
        for (i in 0 until n.childCount) collectNodes(n.getChild(i), w, h, out, seen)
    }

    private fun isClickableChain(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node; var d = 0
        while (cur != null && d < 3) { if (cur.isClickable) return true; cur = cur.parent; d++ }
        return false
    }

    fun tapById(id: Int): Boolean {
        val idx = id - 1
        if (idx !in interactiveCenters.indices) return false
        val (px, py) = interactiveCenters[idx]
        return tapPixel(px.toFloat(), py.toFloat(), 60L)
    }

    fun tapByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val q = query.trim().lowercase()
        val exact = mutableListOf<AccessibilityNodeInfo>(); val partial = mutableListOf<AccessibilityNodeInfo>()
        findNodes(root, q, exact, partial)
        for (node in (exact + partial)) {
            var cur: AccessibilityNodeInfo? = node; var d = 0
            while (cur != null && d < 5) {
                if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                cur = cur.parent; d++
            }
            val r = Rect(); node.getBoundsInScreen(r)
            if (r.width() > 4 && r.height() > 4) return tapPixel(r.centerX().toFloat(), r.centerY().toFloat(), 60L)
        }
        return false
    }

    private fun findNodes(n: AccessibilityNodeInfo?, q: String, exact: MutableList<AccessibilityNodeInfo>, part: MutableList<AccessibilityNodeInfo>) {
        if (n == null) return
        val t = n.text?.toString()?.trim()?.lowercase() ?: ""; val d = n.contentDescription?.toString()?.trim()?.lowercase() ?: ""
        if (t == q || d == q) exact.add(n) else if ((t.isNotEmpty() && t.contains(q)) || (d.isNotEmpty() && d.contains(q))) part.add(n)
        for (i in 0 until n.childCount) findNodes(n.getChild(i), q, exact, part)
    }

    fun typeText(text: String, fieldHint: String?, submit: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val edits = mutableListOf<AccessibilityNodeInfo>()
        findEditables(root, edits)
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
