package com.minimilo.app

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Window

/** A single active Toy share or read-only dump. Main looper only. */
class MuseSendService : AccessibilityService() {
    private val app get() = application as Milo
    private val handler = Handler(Looper.getMainLooper())
    private val now get() = SystemClock.elapsedRealtime()
    private var ticket: ShareTicket? = null
    private var dumpPackage: String? = null
    private var deadline = 0L
    private var openedAt = 0L
    private var windowId = -1
    private var returning: String? = null
    private var homeUntil = 0L
    private var homeSource: String? = null
    private var launchingFrom: String? = null
    private var fallbackNotice: (() -> Unit)? = null
    private var scans = 0
    private var waiting = ""
    private var lastReport = ""
    private val inspect = Runnable { safely { checkScreen() } }
    private val expire = Runnable { timedOut() }
    private val home = Runnable { safely { goHome() } }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (app.mode != BRIDGE) { disableSelf(); return }
        BridgeSend.service = this
        BridgeSend.log("Accessibility connected")
    }
    override fun onInterrupt() = stopWork("Accessibility interrupted")
    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    override fun onDestroy() { disconnect(); super.onDestroy() }
    private fun disconnect() {
        stopWork("Accessibility disconnected")
        if (BridgeSend.service === this) BridgeSend.service = null
    }
    fun stopWork(reason: String = "Bridge stopped") {
        if (ticket != null || dumpPackage != null || returning != null) abort(reason)
        else clear()
    }
    private fun clear() {
        handler.removeCallbacksAndMessages(null)
        ticket?.cancel()
        ticket = null
        dumpPackage = null
        returning = null
        homeUntil = 0L
        homeSource = null
        launchingFrom = null
        fallbackNotice = null
        windowId = -1
        scans = 0
        waiting = ""
        lastReport = ""
    }
    private fun abort(reason: String) {
        if (ticket != null && !reason.startsWith("Click")) BridgeSend.log("Click not attempted · $scans scans")
        clear()
        BridgeSend.abort(app, reason)
    }
    private fun retry(reason: String) {
        if (waiting != reason) BridgeSend.log("Scan $scans · $reason")
        waiting = reason
    }
    private fun timedOut() {
        if (ticket == null && dumpPackage == null) return
        val notify = fallbackNotice
        abort("10 s timeout · " + waiting.ifEmpty { "Muse unavailable" })
        notify?.invoke()
    }
    private fun safely(action: () -> Unit) {
        try { action() } catch (e: RuntimeException) {
            // Exception messages can include app content. Record only the exception class.
            abort("Window error · " + e.javaClass.simpleName)
        }
    }

    fun arm(pkg: String, text: String) {
        stopWork("Replaced by a new share")
        val reason = when {
            !BridgeSend.available(app) -> "Auto-send off"
            !app.enabled -> "Link paused"
            pkg != app.source || pkg.isBlank() || pkg == packageName -> "Unverified target"
            !text.startsWith(SHARE_PREFIX) || text.removePrefix(SHARE_PREFIX).isBlank() -> "Invalid Toy share"
            else -> null
        }
        if (reason != null) { BridgeSend.notArmed(app, reason); return }
        ticket = ShareTicket(pkg, text, now)
        BridgeSend.log("Armed=yes · 500 ms scans for 10 s")
        startChecks()
    }

    // No background monitoring. Check only the launcher's package on a fresh Toy request.
    fun followUp(pkg: String, draft: String, share: Intent, fallback: () -> Unit): Boolean {
        fun denied(reason: String): Boolean { BridgeSend.notArmed(app, reason); return false }
        if (ticket != null || returning != null || dumpPackage != null) return denied("Another request active")
        if (homeSource != pkg || now >= homeUntil) return denied("Open Bridge to start a session")
        if (!BridgeSend.available(app) || app.source != pkg || share.component?.packageName != pkg)
            return denied("Source or setting changed")
        clear()
        return try {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .resolveActivity(packageManager)?.packageName ?: return denied("Home unavailable")
            if (launcher == "android" || launcher == pkg) return denied("Home not verified")
            if (!unlocked()) return denied("Screen locked or off")
            var onHome = false
            active { root -> onHome = root.packageName?.toString() == launcher && foreground(root.windowId) }
            if (!onHome) return denied("Phone is not on Home")
            startActivity(share)
            arm(pkg, draft)
            if (ticket == null) return false
            launchingFrom = launcher
            fallbackNotice = fallback
            true
        } catch (_: RuntimeException) {
            denied("Home launch unavailable")
        }
    }

    fun requestDump(pkg: String) {
        stopWork("Replaced by a diagnostic dump")
        if (app.mode != BRIDGE || pkg.isBlank() || pkg == packageName || pkg != app.source) {
            abort("Dump target unavailable")
            return
        }
        dumpPackage = pkg
        BridgeSend.log("Dump requested · switch to Muse within 10 s")
        startChecks()
    }
    private fun startChecks() {
        deadline = (ticket?.started ?: now) + SHARE_WINDOW
        openedAt = SystemClock.uptimeMillis()
        handler.postDelayed(expire, SHARE_WINDOW)
        // Leave a short handoff interval, then scan at 100, 600, ... 9600 ms.
        handler.postDelayed(inspect, 100L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = ticket?.pkg ?: returning ?: dumpPackage ?: return
        if (event == null || event.eventTime < openedAt) return
        if (app.mode != BRIDGE || app.source != pkg) { abort("Bridge or source changed"); return }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName?.toString() == pkg) {
            if (SendRules.modalClass(event.className?.toString().orEmpty())) abort("Muse dialog open")
            else if (returning != null && event.windowId >= 0 && event.windowId != windowId) {
                abort("Home skipped · window changed")
            }
        } else if (dumpPackage == null && windowId != -1) {
            // IME events do not necessarily change the active app.
            safely {
                active { root ->
                    if (root.packageName?.toString() != pkg) abort("Foreground app changed")
                }
            }
        }
    }

    private fun unlocked() = !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
        getSystemService(PowerManager::class.java).isInteractive

    @Suppress("DEPRECATION")
    private fun active(read: (Node) -> Unit): Boolean {
        val root = rootInActiveWindow ?: return false
        try { read(root) } finally { root.recycle() }
        return true
    }

    @Suppress("DEPRECATION")
    private fun foreground(id: Int): Boolean {
        val all = windows ?: return false
        try {
            val w = all.singleOrNull { it.id == id && it.isActive && it.isFocused &&
                it.type == Window.TYPE_APPLICATION } ?: return false
            return all.none { other ->
                other.id != id && other.layer > w.layer && (other.type == Window.TYPE_APPLICATION ||
                    other.type == Window.TYPE_ACCESSIBILITY_OVERLAY || other.isActive || other.isFocused)
            }
        } finally { all.forEach { it.recycle() } }
    }

    private fun checkScreen() {
        val t = ticket
        val pkg = t?.pkg ?: dumpPackage ?: return
        if (app.mode != BRIDGE || app.source != pkg) { abort("Bridge or source changed"); return }
        if (t != null && (!BridgeSend.available(app) || !app.enabled)) { abort("Auto-send or link off"); return }
        if (now >= deadline || (t != null && !t.live(now))) { timedOut(); return }
        if (!unlocked()) { abort("Screen locked or off"); return }
        scans++
        // Only this timer starts scans. A noisy stream of accessibility events cannot restart it.
        if (now + SCAN_INTERVAL < deadline) handler.postDelayed(inspect, SCAN_INTERVAL)
        val present = active { root ->
            val visible = root.packageName?.toString()
            if (visible != pkg) {
                if (t != null && visible != null && (visible != (launchingFrom ?: packageName) || windowId != -1)) {
                    abort("Foreground is not Muse")
                } else retry("Waiting for Muse")
                return@active
            }
            if (!foreground(root.windowId)) {
                retry("Muse window not focused")
                return@active
            }
            if (windowId != -1 && windowId != root.windowId) BridgeSend.log("Muse switched windows · rescanning")
            windowId = root.windowId
            fallbackNotice = null
            launchingFrom = null
            val complete = ComposerNodes.inspect(root, pkg) { nodes, parts ->
                if (now >= deadline) { timedOut(); return@inspect }
                if (t == null) {
                    if (parts.isEmpty()) retry("No visible Muse nodes")
                    else { clear(); BridgeSend.log(SendRules.dump(parts)) }
                    return@inspect
                }
                val report = mutableListOf<String>()
                val choice = SendRules.choose(parts, t.expected) { report.add(it) }
                val summary = report.joinToString("\n")
                if (summary != lastReport) {
                    report.forEach { BridgeSend.log("#$scans · $it") }
                    lastReport = summary
                }
                when (choice) {
                    is Decision.Loading -> retry(choice.reason)
                    is Decision.Manual -> abort(choice.reason)
                    is Decision.Ready -> clickOnce(t, nodes[choice.editor], nodes[choice.button], parts[choice.button])
                }
            }
            if (!complete) retry("Incomplete Muse node tree")
        }
        if (!present) retry("Active window unavailable")
    }

    private fun clickOnce(t: ShareTicket, editor: Node, button: Node, original: Part) {
        if (ticket !== t || !t.live(now)) { timedOut(); return }
        if (!BridgeSend.available(app) || !app.enabled || t.pkg != app.source || !unlocked()) {
            abort("Settings, source or lock changed")
            return
        }
        if (!foreground(windowId)) { retry("Focus moved before click"); return }
        // spend() invalidates the ticket before making the one ACTION_CLICK call.
        val result = try { ComposerNodes.click(t, windowId, editor, button, original) }
        catch (e: RuntimeException) {
            if (t.live(now)) { retry("Node refresh failed"); return }
            abort("Click error · " + e.javaClass.simpleName)
            return
        }
        when (result) {
            ClickResult.CHANGED -> { retry("Control or marker changed before click"); return }
            ClickResult.EXPIRED -> { timedOut(); return }
            ClickResult.FAILED -> { abort("Click result=false · send manually"); return }
            ClickResult.ACCEPTED -> Unit
        }
        handler.removeCallbacksAndMessages(null)
        ticket = null
        BridgeSend.log("Click result=true · scan $scans")
        if (app.settings.getBoolean(BridgeSend.HOME, true)) {
            returning = t.pkg
            handler.postDelayed(home, 800L)
        } else { clear(); BridgeSend.log("Home after sending is off") }
    }

    private fun goHome() {
        val pkg = returning ?: return
        val id = windowId
        clear()
        if (!BridgeSend.available(app) || !app.enabled || app.source != pkg ||
            !app.settings.getBoolean(BridgeSend.HOME, true)) { abort("Home skipped · settings changed"); return }
        if (!unlocked()) { abort("Home skipped · screen locked"); return }
        var safe = false
        active { root ->
            if (root.packageName?.toString() != pkg || root.windowId != id || !foreground(id)) return@active
            ComposerNodes.inspect(root, pkg) { nodes, parts ->
                val editor = parts.singleOrNull { it.editable }
                safe = editor != null && (editor.text.isEmpty() || nodes[parts.indexOf(editor)].isShowingHintText) &&
                    !SendRules.blocked(parts) && foreground(id)
            }
        }
        if (!safe) { abort("Home skipped · window changed or draft present"); return }
        if (performGlobalAction(GLOBAL_ACTION_HOME)) {
            homeUntil = now + 120_000L
            homeSource = pkg
            BridgeSend.log("Home requested once")
        } else abort("Home rejected")
    }
}
