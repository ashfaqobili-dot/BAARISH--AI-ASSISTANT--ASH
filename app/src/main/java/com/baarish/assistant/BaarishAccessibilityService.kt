package com.baarish.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class BaarishAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: BaarishAccessibilityService? = null
    }

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }

    fun readScreenSummary(): String {
        val root = rootInActiveWindow ?: return "Cannot read screen right now."
        val items = LinkedHashSet<String>()
        collectNodes(root, items)
        if (items.isEmpty()) return "Screen appears empty."
        val res = items.joinToString("\n")
        return if (res.length > 2600) res.substring(0, 2600) + "\n...(truncated)" else res
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: LinkedHashSet<String>) {
        if (node == null || out.size >= 75) return
        val label = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        if (node.isEditable) out.add("[INPUT: ${label ?: "text field"}]")
        else if (label != null) out.add(if (isClickableChain(node)) "[BTN: $label]" else label)
        for (i in 0 until node.childCount) collectNodes(node.getChild(i), out)
    }

    private fun isClickableChain(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node; var d = 0
        while (cur != null && d < 4) { if (cur.isClickable) return true; cur = cur.parent; d++ }
        return false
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
        }
        return false
    }

    private fun findNodes(n: AccessibilityNodeInfo?, q: String, exact: MutableList<AccessibilityNodeInfo>, part: MutableList<AccessibilityNodeInfo>) {
        if (n == null) return
        val t = n.text?.toString()?.trim()?.lowercase() ?: ""; val d = n.contentDescription?.toString()?.trim()?.lowercase() ?: ""
        if (t == q || d == q) exact.add(n) else if ((t.isNotEmpty() && t.contains(q)) || (d.isNotEmpty() && d.contains(q))) part.add(n)
        for (i in 0 until n.childCount) findNodes(n.getChild(i), q, exact, part)
    }

    fun typeText(text: String, fieldHint: String?): Boolean {
        val root = rootInActiveWindow ?: return false
        val edits = mutableListOf<AccessibilityNodeInfo>()
        findEditables(root, edits)
        if (edits.isEmpty()) return false
        val h = fieldHint?.trim()?.lowercase() ?: ""
        val target = (if (h.isNotEmpty()) edits.firstOrNull {
            it.hintText?.toString()?.lowercase()?.contains(h) == true || it.text?.toString()?.lowercase()?.contains(h) == true || it.contentDescription?.toString()?.lowercase()?.contains(h) == true
        } else null) ?: edits.firstOrNull { it.isFocused } ?: edits.first()
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) })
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
            "down" -> { path.moveTo(cx, h * 0.30f); path.lineTo(cx, h * 0.75f) }
            "left" -> { path.moveTo(w * 0.85f, cy); path.lineTo(w * 0.15f, cy) }
            "right" -> { path.moveTo(w * 0.15f, cy); path.lineTo(w * 0.85f, cy) }
            else -> { path.moveTo(cx, h * 0.75f); path.lineTo(cx, h * 0.25f) } // swipe up (scroll down / next reel)
        }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, 320L)).build(), null, null)
    }

    fun tapPercent(xPercent: Float, yPercent: Float): Boolean {
        val dm = resources.displayMetrics
        val x = (xPercent.coerceIn(1f, 99f) / 100f) * dm.widthPixels
        val y = (yPercent.coerceIn(1f, 99f) / 100f) * dm.heightPixels
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, 60L)).build(), null, null)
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
