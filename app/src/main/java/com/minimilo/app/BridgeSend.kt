package com.minimilo.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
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

    /** Only a fresh, automatically opened, nonempty Toy message can reach this method. */
    fun launch(page: MainActivity, app: Milo, target: Intent, text: String): Boolean {
        val current = service
        current?.stopWork()
        val enabled = current != null && available(app) && app.enabled && page.activeBridge &&
            text.isNotBlank() && target.action == Intent.ACTION_SEND
        val resolved = if (enabled) target.resolveActivity(app.packageManager) else null
        val pkg = resolved?.packageName
        val draft = if (pkg != null && pkg == app.source && pkg != app.packageName) toyDraft(text) else null
        val intent = if (draft != null) Intent(target).setComponent(resolved).putExtra(Intent.EXTRA_TEXT, draft) else target
        try {
            page.startActivity(intent)
        } catch (_: RuntimeException) {
            log("Could not open share · manual")
            app.toast("Could not open Muse")
            return false
        }
        if (draft != null && pkg != null && current != null) {
            current.arm(pkg, draft)
        } else if (text.isNotBlank() && available(app)) {
            log(if (current == null) "Accessibility disconnected · manual" else "Unverified share target · manual")
        }
        return true
    }

    /** One new Toy request may follow our own Home action. Never launch over another app. */
    fun nextFromHome(app: Milo, target: Intent, text: String, fallback: () -> Unit): Boolean {
        val current = service ?: return false
        if (!available(app) || !app.enabled || !app.settings.getBoolean(HOME, true) ||
            text.isBlank() || target.action != Intent.ACTION_SEND) return false
        val resolved = target.resolveActivity(app.packageManager) ?: return false
        val pkg = resolved.packageName
        if (pkg != app.source || pkg == app.packageName) return false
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
            if (!it) service?.stopWork()
            log(if (it) "Auto-send on" else "Auto-send off · manual")
        }
        body.toggle("Home after sending", app.settings.getBoolean(HOME, true)) {
            app.settings.edit().putBoolean(HOME, it).apply()
        }
        body.note("After Home, a new Toy message can reopen Muse for two minutes while the unlocked launcher is in front.")
        body.note("Accessibility can read and interact with your screen. Only enable this on Bridge. A matching new Toy draft can be sent to the selected Muse app without another tap.")
        body.action("Open accessibility settings") {
            runCatching { body.context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .onFailure { app.toast("Open Accessibility in Android settings.") }
        }
        body.section("Diagnostics · last 20 events")
        body.note("For a redacted dump, tap below, switch to Muse within 10 seconds, then return here. This check cannot send or press Home.")
        body.action("Dump Muse node tree") {
            val current = service
            when {
                current == null -> log("Dump unavailable · enable accessibility first")
                app.source.isBlank() -> log("Dump unavailable · select Muse first")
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
