package com.minimilo.app

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node

enum class ClickResult { ACCEPTED, CHANGED, FAILED, EXPIRED }

/** Shared by the service and the isolated Android composer test. */
object ComposerNodes {
    /** Collect visible nodes in parent-first order. Never decide using a partial or unbounded tree. */
    @Suppress("DEPRECATION")
    fun inspect(root: Node, pkg: String, block: (List<Node>, List<Part>) -> Unit): Boolean {
        val nodes = ArrayList<Node>()
        val parts = ArrayList<Part>()
        val acquired = ArrayList<Node>()
        val id = root.windowId
        fun visit(n: Node, parent: Int, depth: Int): Boolean {
            if (depth > 64 || acquired.size > 600 || n.windowId != id ||
                n.packageName?.toString() != pkg) return false
            val visible = n.isVisibleToUser
            val index = if (visible) parts.size else parent
            if (visible) {
                val bounds = Rect().also { n.getBoundsInScreen(it) }
                nodes.add(n)
                parts.add(Part(parent, bounds, n.className?.toString().orEmpty(),
                    if (n.isPassword || n.isShowingHintText) "" else n.text?.toString().orEmpty(),
                    if (n.isPassword) "" else n.contentDescription?.toString().orEmpty(),
                    n.viewIdResourceName.orEmpty(), canClick(n), n.isEditable, n.isEnabled, n.isPassword, n.isCheckable))
            }
            val count = n.childCount
            if (count > 600) return false
            for (i in 0 until count) {
                val child = n.getChild(i) ?: return false
                acquired.add(child)
                if (!visit(child, index, depth + 1)) return false
            }
            return true
        }
        try {
            if (!visit(root, -1, 0)) return false
            block(nodes, parts)
            return true
        } finally { acquired.forEach { it.recycle() } }
    }

    private fun canClick(node: Node) = node.isClickable || node.actionList.any { it.id == Node.ACTION_CLICK }

    fun click(ticket: ShareTicket, id: Int, editor: Node, button: Node, original: Part): ClickResult {
        if (!button.refresh() || !button.isVisibleToUser || !canClick(button) || !button.isEnabled ||
            button.isCheckable || button.isEditable || button.packageName?.toString() != ticket.pkg ||
            button.windowId != id || button.className?.toString().orEmpty() != original.kind ||
            button.viewIdResourceName.orEmpty() != original.resource ||
            button.text?.toString().orEmpty() != original.text ||
            button.contentDescription?.toString().orEmpty() != original.description ||
            Rect().also { button.getBoundsInScreen(it) } != original.bounds ||
            !editor.refresh() || editor.packageName?.toString() != ticket.pkg || editor.windowId != id ||
            !editor.isVisibleToUser || !editor.isEnabled || !editor.isEditable || editor.isPassword ||
            editor.isShowingHintText || !taggedDraft(editor.text)) {
            // No action was dispatched. The caller may inspect a fresh tree until expiry.
            return ClickResult.CHANGED
        }
        val time = SystemClock.elapsedRealtime()
        if (!ticket.live(time)) return ClickResult.EXPIRED
        val accepted = ticket.spend(time) { button.performAction(Node.ACTION_CLICK) }
        return if (accepted) ClickResult.ACCEPTED else ClickResult.FAILED
    }
}
