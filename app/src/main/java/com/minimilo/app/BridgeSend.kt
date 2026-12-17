package com.minimilo.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** Bridge-only integration. All state belongs to the main looper, never to a file or a network log. */
object BridgeSend {
    const val AUTO = "autoSendMuse"
    const val HOME = "homeAfterMuse"
    var service: MuseSendService? = null
    private val events = ArrayDeque<String>()
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var revision = 0L

    fun log(message: String) {
        if (events.size >= 20) events.removeFirst()
        events.addLast(clock.format(Date()) + "  " + message)
        revision++
    }

    fun abort(app: Milo, reason: String) {
        if (app.mode != BRIDGE) return
        log("Stopped · $reason")
        app.toast("Mini Milo · $reason")
    }
    fun notArmed(app: Milo, reason: String) = abort(app, "Armed=no · $reason")

    // Dumps stay in the secret panel. The status log contains only sanitized step summaries.
    fun summary(): String = events.toList().asReversed().filterNot { it.contains("Muse tree (") }
        .joinToString("\n").ifEmpty { "Waiting for a Toy message" }

    fun statusLog(body: LinearLayout, app: Milo): () -> Unit {
        val card = body.card()
        card.note("Auto-send log", 16, MINT, 0)
        val connection = card.note("", 12)
        val items = card.note("", 12).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        var expanded = false
        var version = -1L
        fun render() {
            val all = summary()
            items.text = if (expanded) all else all.lineSequence().take(6).joinToString("\n")
            version = revision
        }
        val toggle = card.action("Show all events") {
            expanded = !expanded
            render()
        }
        card.action("Copy auto-send log") {
            val clipboard = app.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Mini Milo diagnostics", summary()))
            app.toast("Auto-send log copied")
        }
        return {
            val state = if (service == null) "Service disconnected" else "Service connected"
            if (connection.text != state) connection.text = state
            if (version != revision) render()
            val label = if (expanded) "Show latest events" else "Show all events"
            if (toggle.text != label) toggle.text = label
        }
    }

    fun component(app: Milo) = ComponentName(app, MuseSendService::class.java)
    fun available(app: Milo) = app.mode == BRIDGE && app.settings.getBoolean(AUTO, true)
    fun setBridge(app: Milo, enabled: Boolean) {
        if (!enabled) {
            val current = service
            current?.stopWork()
            current?.disableSelf()
            service = null
            events.clear()
            revision++
        }
        val pm = app.packageManager
        val name = component(app)
        val flag = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        if (pm.getComponentEnabledSetting(name) != flag) {
            pm.setComponentEnabledSetting(name, flag, PackageManager.DONT_KILL_APP)
        }
    }
    private fun granted(app: Milo): Boolean {
        if (app.mode != BRIDGE) return false
        val manager = app.getSystemService(AccessibilityManager::class.java) ?: return false
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { ComponentName.unflattenFromString(it.id.orEmpty()) == component(app) }
    }
    fun status(app: Milo): String {
        val toggle = if (available(app)) "on" else "off"
        val access = if (granted(app)) "granted" else "missing"
        return "Auto-send: $toggle · accessibility: $access"
    }

    private fun problem(app: Milo, target: Intent, text: String): String? = when {
        !available(app) -> "Auto-send off"
        !app.enabled -> "Link paused"
        text.isBlank() || target.action != Intent.ACTION_SEND -> "Open-only request, no draft"
        service == null && granted(app) -> "Granted but service disconnected"
        service == null -> "Accessibility missing"
        else -> null
    }

    /** Only fresh Toy shares may arm a send. Keep manual paths usable and explain their outcome. */
    fun launch(page: MainActivity, app: Milo, target: Intent, text: String): Boolean {
        val current = service
        current?.stopWork("Replaced by a new share")
        var reason = problem(app, target, text)
        if (!page.activeBridge) reason = "Bridge is not visible"
        val resolved = if (reason == null) target.resolveActivity(app.packageManager) else null
        val pkg = resolved?.packageName
        if (reason == null && (pkg == null || pkg != app.source || pkg == app.packageName)) {
            reason = "Muse target not verified"
        }
        val draft = if (reason == null) toyDraft(text) else null
        val intent = if (draft != null) Intent(target).setComponent(resolved).putExtra(Intent.EXTRA_TEXT, draft) else target
        try {
            page.startActivity(intent)
        } catch (_: RuntimeException) {
            notArmed(app, "Could not open Muse")
            return false
        }
        if (draft != null && pkg != null && current != null) current.arm(pkg, draft)
        else notArmed(app, reason ?: "Service disconnected")
        return true
    }

    /** One new Toy request may follow our own Home action. Never launch over another app. */
    fun nextFromHome(app: Milo, target: Intent, text: String, fallback: () -> Unit): Boolean {
        fun denied(reason: String): Boolean { notArmed(app, reason); return false }
        problem(app, target, text)?.let { return denied(it) }
        val current = service ?: return denied("Service disconnected")
        if (!app.settings.getBoolean(HOME, true)) return denied("Bridge backgrounded, Home off")
        val resolved = target.resolveActivity(app.packageManager) ?: return denied("No Muse share target")
        val pkg = resolved.packageName
        if (pkg != app.source || pkg == app.packageName) return denied("Muse target not verified")
        val draft = toyDraft(text)
        val share = Intent(target).setComponent(resolved).putExtra(Intent.EXTRA_TEXT, draft)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return current.followUp(pkg, draft, share, fallback)
    }

    /** Called only from the role panel's Bridge settings. */
    fun controls(body: LinearLayout, app: Milo): () -> Unit {
        body.section("Muse auto-send")
        val statusLine = body.note("")
        body.toggle("Auto-send", available(app)) {
            app.settings.edit().putBoolean(AUTO, it).apply()
            if (!it) service?.stopWork("Auto-send turned off")
            log(if (it) "Auto-send on" else "Auto-send off · manual")
        }
        body.toggle("Home after sending", app.settings.getBoolean(HOME, true)) {
            app.settings.edit().putBoolean(HOME, it).apply()
        }
        body.note("After Home, a new Toy message can reopen Muse for two minutes while the unlocked launcher is in front.")
        body.note("Accessibility can read and interact with your screen. Only enable this on Bridge. During the 10-second scan any editable Muse draft containing [Mini Milo] can be sent, even if edited.")
        body.action("Open accessibility settings") {
            runCatching { body.context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .onFailure { app.toast("Open Accessibility in Android settings.") }
        }
        body.section("Diagnostics · last 20 events")
        body.note("For a redacted dump, tap below, switch to Muse within 10 seconds, then return here. This check cannot send or press Home.")
        body.action("Dump Muse node tree") {
            val current = service
            when {
                current == null -> abort(app, "Dump unavailable · enable accessibility first")
                app.source.isBlank() -> abort(app, "Dump unavailable · select Muse first")
                else -> { current.requestDump(app.source); app.toast("Switch to Muse within 10 seconds") }
            }
        }
        val output = body.note("", 12).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        var last = -1L
        return {
            val s = status(app)
            if (statusLine.text != s) statusLine.text = s
            if (last != revision) {
                output.text = events.toList().asReversed().joinToString("\n\n").ifEmpty { "No events yet." }
                last = revision
            }
        }
    }
}
