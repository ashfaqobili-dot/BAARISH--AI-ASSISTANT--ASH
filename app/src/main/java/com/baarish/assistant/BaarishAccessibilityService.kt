package com.baarish.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class BaarishAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: BaarishAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    fun readScreenSummary(): String {
        val root = rootInActiveWindow ?: return "Cannot read screen right now."
        val items = LinkedHashSet<String>()
        collectNodes(root, items)
        if (items.isEmpty()) return "Screen appears empty."
        val result = items.joinToString("\n")
        return if (result.length > 2600) result.substring(0, 2600) + "\n...(truncated)" else result
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: LinkedHashSet<String>) {
        if (node == null || out.size >= 75) return
        val label = (node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() })

        if (node.isEditable) {
            out.add("[INPUT: ${label ?: "text field"}]")
        } else if (label != null) {
            val clickable = isClickableChain(node)
            out.add(if (clickable) "[BTN: $label]" else label)
        }

        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out)
        }
    }

    private fun isClickableChain(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 4) {
            if (cur.isClickable) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    fun tapByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val q = query.trim().lowercase()
        val exact = mutableListOf<AccessibilityNodeInfo>()
        val partial = mutableListOf<AccessibilityNodeInfo>()
        findMatchingNodes(root, q, exact, partial)

        val candidates = exact + partial
        for (node in candidates) {
            var cur: AccessibilityNodeInfo? = node
            var depth = 0
            while (cur != null && depth < 5) {
                if (cur.isClickable) {
                    if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                }
                cur = cur.parent
                depth++
            }
        }
        return false
    }

    private fun findMatchingNodes(
        node: AccessibilityNodeInfo?,
        q: String,
        exact: MutableList<AccessibilityNodeInfo>,
        partial: MutableList<AccessibilityNodeInfo>
    ) {
        if (node == null) return
        val t = node.text?.toString()?.trim()?.lowercase() ?: ""
        val d = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
        if (t == q || d == q) exact.add(node)
        else if ((t.isNotEmpty() && t.contains(q)) || (d.isNotEmpty() && d.contains(q))) partial.add(node)

        for (i in 0 until node.childCount) {
            findMatchingNodes(node.getChild(i), q, exact, partial)
        }
    }

    fun typeText(text: String, fieldHint: String?): Boolean {
        val root = rootInActiveWindow ?: return false
        val editables = mutableListOf<AccessibilityNodeInfo>()
        findEditables(root, editables)
        if (editables.isEmpty()) return false

        val hintLower = fieldHint?.trim()?.lowercase() ?: ""
        val target = (if (hintLower.isNotEmpty()) {
            editables.firstOrNull {
                (it.hintText?.toString()?.lowercase()?.contains(hintLower) == true) ||
                    (it.text?.toString()?.lowercase()?.contains(hintLower) == true) ||
                    (it.contentDescription?.toString()?.lowercase()?.contains(hintLower) == true)
            }
        } else null) ?: editables.firstOrNull { it.isFocused } ?: editables.first()

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditables(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null) return
        if (node.isEditable) out.add(node)
        for (i in 0 until node.childCount) findEditables(node.getChild(i), out)
    }

    fun scrollScreen(direction: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findScrollable(root) ?: return false
        val action = if (direction.lowercase() in listOf("up", "back", "backward", "left")) {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        return scrollable.performAction(action)
    }

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val found = findScrollable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun pressNav(action: String): Boolean {
        return when (action.lowercase()) {
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            else -> performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }
}
