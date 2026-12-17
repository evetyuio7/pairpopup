package com.minimilo.app

import android.graphics.Rect
import java.util.Locale

const val SHARE_PREFIX = "[Mini Milo] "
fun toyDraft(text: String) = if (text.startsWith(SHARE_PREFIX)) text else SHARE_PREFIX + text

/** A ticket is never persisted or reused. Spend it before making a Binder call, even if that call fails. */
class ShareTicket(val pkg: String, val expected: String, val started: Long) {
    private var spent = false
    fun live(now: Long) = !spent && now - started in 0L until 10_000L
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
    object Loading : Decision()
    class Manual(val reason: String) : Decision()
    class Ready(val editor: Int, val button: Int, val method: String) : Decision()
}

object SendRules {
    private val auxiliary = Regex(
        """(?i)mic(rophone)?|voice|attach|camera|plus|record|audio|gallery|photo|emoji|sticker|upload|file|add[_ ]|add$|video|search|clear|cancel|delete|close|menu|options|more|stop|dictat|resend|sender|schedule|send later|send to"""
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
            (!p.editable && (p.clickable || p.kind.endsWith("Button") || p.kind.endsWith("TextView")) &&
                (sensitive.containsMatchIn(p.text.take(128)) || sensitive.containsMatchIn(p.description.take(128))))
    }

    fun choose(parts: List<Part>, expected: String, log: (String) -> Unit): Decision {
        if (blocked(parts)) return Decision.Manual("Dialog or sensitive control present")
        val fields = parts.indices.filter { parts[it].editable }
        if (fields.isEmpty()) return Decision.Loading
        if (fields.size != 1) return Decision.Manual("Multiple editable fields")
        val editor = fields.single()
        val input = parts[editor]
        if (input.text != expected) return Decision.Manual("Text mismatch")
        if (!input.enabled || input.bounds.isEmpty) return Decision.Manual("Composer unavailable")
        log("Text verified")
        val targets = linkedMapOf<Int, MutableList<Part>>()
        val nearEditor = mutableSetOf<Int>()
        for ((i, p) in parts.withIndex()) {
            var index = i
            while (index >= 0 && !parts[index].clickable) index = parts[index].parent
            if (index >= 0) targets.getOrPut(index) { mutableListOf() }.add(p)
            var parent = p.parent
            while (parent >= 0) {
                if (parent == editor) nearEditor.add(i)
                if (i == editor) nearEditor.add(parent)
                parent = parts[parent].parent
            }
        }
        val named = mutableListOf<Int>()
        val icons = mutableListOf<Int>()
        val excluded = mutableListOf<String>()
        val descriptions = mutableMapOf<Int, String>()
        for ((i, nodes) in targets) {
            val button = parts[i]
            val rect = button.bounds
            if (i == editor || i in nearEditor || button.editable || rect.isEmpty || button.checkable) continue
            val labels = nodes.flatMap { listOf(it.text, it.description) }.filter { it.isNotBlank() }
            // A clickable transcript containing the word "send" is not a composer control.
            val label = labels.firstOrNull { label ->
                label.contains("Send", true) && label.length <= 64 && !label.contains('\n') &&
                    (label.lowercase(Locale.ROOT) in safeLabels ||
                        button.kind.endsWith("Button") || nodes.any { it.description == label } ||
                        (rect.top < input.bounds.bottom && rect.bottom > input.bounds.top))
            }
            val skip = nodes.any { auxiliary.containsMatchIn(it.resource.substringAfterLast('/')) } ||
                labels.any { auxiliary.containsMatchIn(it) || sensitive.containsMatchIn(it) || it in setOf("+", "＋") }
            val adjacent = rect.left >= input.bounds.right && rect.top < input.bounds.bottom &&
                rect.bottom > input.bounds.top
            if (skip) {
                if (adjacent || label != null) excluded.add("excluded " + rect.toShortString())
                continue
            }
            if (label != null) {
                descriptions[i] = if (redact(label) == "[redacted]") "Send (partial label)" else redact(label)
                if (button.enabled) named.add(i)
                else return Decision.Manual("Send disabled " + rect.toShortString())
            } else if (labels.isEmpty() && adjacent && button.enabled) icons.add(i)
        }
        val options = if (named.isNotEmpty()) named else icons
        val method = if (named.isNotEmpty()) "Send" else "unlabelled"
        val details = options.map { (descriptions[it] ?: method) + " " + parts[it].bounds.toShortString() } + excluded
        log("Candidates: " + details.ifEmpty { listOf("none") }.joinToString(", "))
        if (options.isEmpty()) return Decision.Loading
        val best = if (named.isNotEmpty()) named else {
            fun area(i: Int) = parts[i].bounds.run { width().toLong() * height() }
            val smallest = icons.minOf { area(it) }
            icons.filter { area(it) == smallest }
        }
        if (best.size != 1) return Decision.Manual("Ambiguous Send candidates")
        return Decision.Ready(editor, best.single(), method)
    }
}
