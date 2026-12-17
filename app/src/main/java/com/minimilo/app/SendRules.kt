package com.minimilo.app

import android.graphics.Rect
import java.util.Locale

const val SHARE_MARKER = "[Mini Milo]"
const val SHARE_PREFIX = "$SHARE_MARKER "
const val SCAN_INTERVAL = 500L
const val SHARE_WINDOW = 10_000L
fun taggedDraft(text: CharSequence?) = text?.contains(SHARE_MARKER) == true
fun toyDraft(text: String) = if (text.startsWith(SHARE_PREFIX)) text else SHARE_PREFIX + text

/** A ticket is never persisted or reused. Spend it before making a Binder call, even if that call fails. */
class ShareTicket(val pkg: String, val expected: String, val started: Long) {
    private var spent = false
    fun live(now: Long) = !spent && now - started in 0L until SHARE_WINDOW
    fun cancel() { spent = true }
    fun spend(now: Long, action: () -> Boolean): Boolean {
        if (!live(now)) return false
        spent = true
        return action()
    }
}

/** A snapshot is scoped to one inspection and discarded immediately. Never stringify raw screen data. */
class Part(
    val parent: Int, val bounds: Rect, val kind: String = "android.view.View",
    val text: String = "", val description: String = "", val resource: String = "",
    val clickable: Boolean = false, val editable: Boolean = false,
    val enabled: Boolean = true, val password: Boolean = false, val checkable: Boolean = false
)

sealed class Decision {
    class Loading(val reason: String) : Decision()
    class Manual(val reason: String) : Decision()
    class Ready(val editor: Int, val button: Int, val method: String) : Decision()
}

object SendRules {
    private val auxiliary = Regex(
        """(?i)mic(rophone)?|voice|attach|camera|plus|record|audio|gallery|photo|emoji|sticker|upload|file|add[_ ]|add$|video|search|clear|cancel|delete|close|menu|options|more|stop|dictat|resend|sender|schedule|send later|send to|keyboard|settings|expand|thumb|reaction|feedback|picker|translate|link_button|switch|tools"""
    )
    private val sensitive = Regex(
        """(?i)\b(allow|deny|permission|approve|approval|accept|confirm|authorize|authorise|authenticate|pay|payment|purchase|checkout|transfer|money|buy|unlock|password|passcode|sign in|log in|verification|subscribe)\b"""
    )
    private val dialog = Regex("(?i)dialog|popup|permissioncontroller|bottomsheet|alertdialog|payment|approval")
    private val safeLabels = setOf("send", "send message", "send a message", "send chat", "send now",
        "mic", "microphone", "voice", "voice input", "attach", "attach file", "camera", "plus", "add",
        "record", "stop", "cancel", "close", "back", "more", "emoji", "message", "type a message")
    fun modalClass(s: String) = dialog.containsMatchIn(s)

    // Keep diagnostics useful without echoing arbitrary conversations, accessibility labels or drafts.
    fun redact(raw: String): String {
        if (raw.isEmpty()) return "–"
        if (raw.length <= 32 && raw.lowercase(Locale.ROOT) in safeLabels) return raw
        return "[redacted]"
    }
    fun dump(parts: List<Part>): String = buildString {
        append("Muse tree (").append(parts.size).append(" nodes, redacted)")
        for ((i, p) in parts.withIndex()) {
            val cls = p.kind.takeIf { it.length <= 120 && it.all { c -> c.isLetterOrDigit() || c in "._$" } } ?: "View"
            val control = p.clickable || p.kind.endsWith("Button") ||
                (p.parent >= 0 && parts[p.parent].clickable)
            fun field(s: String) = if ((!control || p.password || p.editable) && s.isNotEmpty()) "[redacted]" else redact(s)
            append("\n#").append(i).append(" parent=").append(p.parent).append(' ').append(cls)
            append(" text=").append(field(p.text)).append(" description=").append(field(p.description))
            append(" bounds=").append(p.bounds.toShortString()).append(" clickable=").append(p.clickable)
            append(" editable=").append(p.editable)
        }
    }

    fun blocked(parts: List<Part>): Boolean = parts.any { p ->
        p.password || modalClass(p.kind) ||
            p.resource.startsWith("android:id/button") || p.resource == "android:id/alertTitle" ||
            p.resource == "android:id/parentPanel" || modalClass(p.resource) ||
            (!p.editable && (p.clickable || p.kind.endsWith("Button") ||
                (p.parent >= 0 && parts[p.parent].clickable)) &&
                (sensitive.containsMatchIn(p.text.take(128)) || sensitive.containsMatchIn(p.description.take(128))))
    }

    // Muse may draw the action over the corner of a multiline editor, beside it or just below it.
    // Geometry is only used to rank nodes. The action always goes to an accessibility node.
    private fun bottomRight(input: Rect, r: Rect): Boolean {
        val reach = maxOf(input.height().coerceAtMost(input.width() / 2), input.width() / 4, 1)
        return r.centerX() >= input.right - input.width() / 3 &&
            r.left <= input.right + reach && r.right <= input.right + reach * 2 &&
            r.centerY() >= maxOf(input.top, input.bottom - reach) &&
            r.centerY() <= input.bottom + reach && r.width() <= reach * 2 && r.height() <= reach * 2
    }

    private fun yn(value: Boolean) = if (value) "yes" else "no"

    fun choose(parts: List<Part>, expected: String, log: (String) -> Unit): Decision {
        if (blocked(parts)) return Decision.Manual("Dialog or sensitive control")
        val fields = parts.indices.filter { parts[it].editable }
        val tagged = fields.filter { taggedDraft(parts[it].text) }
        val editor = tagged.singleOrNull() ?: fields.singleOrNull()
        val input = editor?.let { parts[it] }
        val exact = fields.any { parts[it].text == expected }
        val hasText = fields.any { parts[it].text.isNotBlank() }
        log("Composer found=${yn(fields.isNotEmpty())} · text=${yn(hasText)} · exact=${yn(exact)} · marker=${yn(tagged.isNotEmpty())}")
        if (tagged.size > 1) return Decision.Loading("Multiple tagged composers")

        val targets = linkedMapOf<Int, MutableList<Part>>()
        val exclude = mutableSetOf<Int>()
        var labelWithoutButton = false
        for ((i, p) in parts.withIndex()) {
            var parent = p.parent
            var insideField = p.editable
            while (parent >= 0) {
                if (parts[parent].editable) insideField = true
                if (p.editable) exclude.add(parent)
                parent = parts[parent].parent
            }
            if (insideField) continue
            var index = i
            while (index >= 0 && !parts[index].clickable) index = parts[index].parent
            if (index >= 0) targets.getOrPut(index) { mutableListOf() }.add(p)
            else if (listOf(p.text, p.description).any { it.trim().equals("send", true) ||
                    it.trim().equals("send message", true) }) labelWithoutButton = true
        }
        val named = mutableListOf<Int>()
        val icons = mutableListOf<Int>()
        val source = mutableMapOf<Int, String>()
        var disabled = false
        val arrows = setOf("➤", "➢", "➜", "➔", "⬆", "↑", "▶", "⮕")
        for ((i, nodes) in targets) {
            val button = parts[i]
            val rect = button.bounds
            if (i in exclude || button.editable || button.checkable || rect.isEmpty) continue
            val labels = nodes.flatMap { listOf(it.text.trim(), it.description.trim()) }.filter { it.isNotEmpty() }
            val skip = nodes.any { auxiliary.containsMatchIn(it.resource.substringAfterLast('/')) } ||
                labels.any { auxiliary.containsMatchIn(it) || sensitive.containsMatchIn(it) || it in setOf("+", "＋") }
            if (skip) continue
            // A transcript containing the word "send" must not become a Send control.
            fun sendLabel(label: String, description: Boolean): Boolean {
                val value = label.trim()
                if (value.length !in 4..64 || !value.contains("Send", true) || '\n' in value) return false
                return value.lowercase(Locale.ROOT) in safeLabels || description ||
                    button.kind.endsWith("Button") || (input != null && bottomRight(input.bounds, rect))
            }
            val desc = nodes.any { sendLabel(it.description, true) }
            val text = nodes.any { sendLabel(it.text, false) }
            if (desc || text) {
                if (!button.enabled) { disabled = true; continue }
                named.add(i)
                source[i] = if (desc) "description" else "text"
            } else if (input != null && button.enabled && labels.all { it in arrows } &&
                bottomRight(input.bounds, rect)) {
                icons.add(i)
                source[i] = "bottom-right"
            }
        }

        val options = when {
            named.isNotEmpty() -> named
            disabled || labelWithoutButton -> emptyList()
            else -> icons
        }
        val found = options.isNotEmpty() || disabled || labelWithoutButton
        val details = when {
            options.isNotEmpty() -> options.take(4).joinToString(" ") { source[it] + " " + parts[it].bounds.toShortString() }
            disabled -> "disabled"
            labelWithoutButton -> "no clickable parent"
            else -> "no matching control"
        }
        log("Send found=${yn(found)} · clickable=${yn(options.isNotEmpty() || disabled)} · $details")
        if (fields.isEmpty()) return Decision.Loading("Composer not found")
        if (!hasText) return Decision.Loading("Composer text missing")
        if (input == null || editor == null || !taggedDraft(input.text)) return Decision.Loading("Draft lacks $SHARE_MARKER")
        if (!input.enabled || input.bounds.isEmpty) return Decision.Loading("Composer unavailable")
        if (options.isEmpty()) return Decision.Loading(when {
            disabled -> "Send disabled"
            labelWithoutButton -> "Send is not clickable"
            else -> "Send not found"
        })
        if (named.size > 1) return Decision.Loading("Multiple Send buttons")
        val best = if (named.isNotEmpty()) named.single() else {
            // Prefer the furthest right control in the bottom band. Never guess between ties.
            val right = icons.maxOf { parts[it].bounds.right }
            val edge = icons.filter { parts[it].bounds.right == right }
            val bottom = edge.maxOf { parts[it].bounds.bottom }
            edge.singleOrNull { parts[it].bounds.bottom == bottom }
                ?: return Decision.Loading("Ambiguous bottom-right controls")
        }
        return Decision.Ready(editor, best, source.getValue(best))
    }
}
