package com.minimilo.app

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Window

/** One foreground Muse share, or one explicitly requested read-only diagnostic. All work runs on main. */
class MuseSendService : AccessibilityService() {
    private val app get() = application as Milo
    private val handler = Handler(Looper.getMainLooper())
    private val now get() = SystemClock.elapsedRealtime()
    private var ticket: ShareTicket? = null
    private var dumpPackage: String? = null
    private var deadline = 0L
    private var openedAt = 0L
    private var windowId = -1
    private var candidate: String? = null
    private var stableAt = 0L
    private var lastCandidates = ""
    private var verified = false
    private var returning: String? = null
    private var homeUntil = 0L
    private var homeSource: String? = null
    private var launchingFrom: String? = null
    private var fallbackNotice: (() -> Unit)? = null
    private val inspect = Runnable { safely { checkScreen() } }
    private val expire = Runnable {
        if (ticket != null || dumpPackage != null) finishWork("Expired · no action")
    }
    private val home = Runnable { safely { goHome() } }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (app.mode != BRIDGE) { disableSelf(); return }
        BridgeSend.service = this
        BridgeSend.log("Accessibility connected")
    }
    override fun onInterrupt() = stopWork()
    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }
    override fun onDestroy() { disconnect(); super.onDestroy() }
    private fun disconnect() {
        stopWork()
        if (BridgeSend.service === this) BridgeSend.service = null
    }
    fun stopWork() {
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
        candidate = null
        verified = false
        lastCandidates = ""
    }
    private fun finishWork(message: String) {
        stopWork()
        if (app.mode == BRIDGE) BridgeSend.log(message)
    }
    private fun safely(action: () -> Unit) {
        try { action() } catch (_: RuntimeException) { finishWork("Window unavailable · manual") }
    }

    fun arm(pkg: String, text: String) {
        stopWork()
        if (!BridgeSend.available(app) || !app.enabled || pkg != app.source || pkg.isBlank() ||
            pkg == packageName || !text.startsWith(SHARE_PREFIX) || text.removePrefix(SHARE_PREFIX).isBlank()) return
        ticket = ShareTicket(pkg, text, now)
        BridgeSend.log("Armed for 10 s · $pkg")
        startChecks()
    }
    // No background monitoring. Check only the launcher's package on a fresh Toy request.
    fun followUp(pkg: String, draft: String, share: Intent, fallback: () -> Unit): Boolean {
        if (homeSource != pkg || now >= homeUntil || ticket != null || returning != null ||
            !BridgeSend.available(app) || app.source != pkg || share.component?.packageName != pkg) return false
        stopWork()
        return try {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .resolveActivity(packageManager)?.packageName ?: return false
            if (launcher == "android" || launcher == pkg) return false
            var onHome = false
            active { root -> onHome = root.packageName?.toString() == launcher && foreground(root.windowId) }
            if (!onHome) return false
            startActivity(share)
            arm(pkg, draft)
            if (ticket == null) return false
            launchingFrom = launcher
            fallbackNotice = fallback
            true
        } catch (_: RuntimeException) {
            finishWork("Home launch unavailable · use the notification")
            false
        }
    }

    fun requestDump(pkg: String) {
        stopWork()
        if (app.mode != BRIDGE || pkg.isBlank() || pkg == packageName || pkg != app.source) return
        dumpPackage = pkg
        BridgeSend.log("Dump requested · switch to Muse within 10 s")
        startChecks()
    }
    private fun startChecks() {
        deadline = (ticket?.started ?: now) + 10_000L
        openedAt = SystemClock.uptimeMillis()
        handler.postDelayed(expire, 10_000L)
        schedule(280)
    }
    private fun schedule(delay: Long) {
        handler.removeCallbacks(inspect)
        handler.postDelayed(inspect, delay)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = ticket?.pkg ?: returning ?: dumpPackage ?: return
        if (event == null || event.eventTime < openedAt) return
        if (app.mode != BRIDGE || app.source != pkg) { stopWork(); return }
        val state = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (event.packageName?.toString() == pkg) {
            if (state && SendRules.modalClass(event.className?.toString().orEmpty())) {
                finishWork("Dialog · no action")
            } else if (windowId != -1 && state && event.windowId >= 0 && event.windowId != windowId) {
                finishWork("Muse window changed · no action")
            }
        } else if (state && dumpPackage == null) {
            // A keyboard can generate state events without replacing the foreground app.
            safely {
                active { root ->
                    val visible = root.packageName?.toString()
                    if (visible != pkg && !(windowId == -1 && visible == (launchingFrom ?: packageName))) {
                        finishWork("Foreground changed · no action")
                    }
                }
            }
        }
    }

    /** Ignore events from the IME. Never read the contents of a different app. */
    @Suppress("DEPRECATION")
    private fun active(read: (Node) -> Unit): Boolean {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive) {
            finishWork("Screen locked or off · no action")
            return false
        }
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

    /** Collect visible nodes in parent-first order. Never decide using a partial or unbounded tree. */
    @Suppress("DEPRECATION")
    private fun scan(root: Node, pkg: String, block: (List<Node>, List<Part>) -> Unit) {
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
                    if (n.isPassword) "" else n.text?.toString().orEmpty(),
                    if (n.isPassword) "" else n.contentDescription?.toString().orEmpty(),
                    n.viewIdResourceName.orEmpty(), n.isClickable, n.isEditable, n.isEnabled, n.isPassword, n.isCheckable))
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
            if (!visit(root, -1, 0)) finishWork("Incomplete or mixed window · manual")
            else block(nodes, parts)
        } finally { acquired.forEach { it.recycle() } }
    }

    private fun checkScreen() {
        val t = ticket
        val pkg = t?.pkg ?: dumpPackage ?: return
        if (app.mode != BRIDGE || app.source != pkg ||
            (t != null && (!BridgeSend.available(app) || !app.enabled))) { stopWork(); return }
        if (now >= deadline) { finishWork("Expired · no action"); return }
        if (t != null && !t.live(now)) { finishWork("Expired · manual"); return }
        schedule(250)
        active { root ->
            val visible = root.packageName?.toString()
            if (visible != pkg) {
                if (t != null && (visible != (launchingFrom ?: packageName) || windowId != -1)) {
                    finishWork("Package mismatch · manual")
                } else if (launchingFrom != null && t != null && now - t.started >= 2200L) {
                    val notify = fallbackNotice
                    finishWork("Muse stayed in background · use the notification")
                    notify?.invoke()
                }
                return@active
            }
            if (!foreground(root.windowId)) {
                if (windowId != -1) finishWork("Focus changed or covered · manual")
                return@active
            }
            if (windowId != -1 && windowId != root.windowId) {
                finishWork("Window changed · no action")
                return@active
            }
            windowId = root.windowId
            fallbackNotice = null
            launchingFrom = null
            scan(root, pkg) { nodes, parts ->
                if (now >= deadline) { finishWork("Expired · no action"); return@scan }
                if (t == null) {
                    if (parts.isNotEmpty()) finishWork(SendRules.dump(parts))
                    return@scan
                }
                val choice = SendRules.choose(parts, t.expected) { message ->
                    if (message == "Text verified") {
                        if (!verified) BridgeSend.log(message)
                        verified = true
                    } else if (lastCandidates != message) {
                        lastCandidates = message
                        BridgeSend.log(message)
                    }
                }
                when (choice) {
                    Decision.Loading -> if (candidate != null || (verified && parts.none { it.editable })) {
                        finishWork("Composer changed · manual")
                    }
                    is Decision.Manual -> finishWork(choice.reason + " · manual")
                    is Decision.Ready -> {
                        val signature = choice.method + parts[choice.button].bounds.toShortString() +
                            parts[choice.editor].bounds.toShortString()
                        if (candidate == null) {
                            candidate = signature
                            stableAt = now
                            schedule(310)
                        } else if (candidate != signature) {
                            finishWork("Send target moved · manual")
                        } else if (now - stableAt >= 250) {
                            clickOnce(t, nodes[choice.editor], nodes[choice.button], parts[choice.button].bounds)
                        }
                    }
                }
            }
        }
    }

    private fun clickOnce(t: ShareTicket, editor: Node, button: Node, original: Rect) {
        if (ticket !== t || !t.live(now) || !BridgeSend.available(app) || !app.enabled || t.pkg != app.source ||
            !button.refresh() || !button.isVisibleToUser || !button.isClickable || !button.isEnabled ||
            button.packageName?.toString() != t.pkg || button.windowId != windowId ||
            Rect().also { button.getBoundsInScreen(it) } != original || !foreground(windowId) ||
            !editor.refresh() || editor.packageName?.toString() != t.pkg || editor.windowId != windowId ||
            !editor.isVisibleToUser || !editor.isEditable || editor.isPassword || editor.text?.toString() != t.expected) {
            finishWork("Final text or foreground mismatch · manual")
            return
        }
        // Remove every route to a second click before the asynchronous framework event can arrive.
        handler.removeCallbacksAndMessages(null)
        ticket = null
        val accepted = t.spend(now) { button.performAction(Node.ACTION_CLICK) }
        if (!accepted) { finishWork("Click rejected or expired · manual, no retry"); return }
        BridgeSend.log("Clicked Send once")
        if (app.settings.getBoolean(BridgeSend.HOME, true)) {
            returning = t.pkg
            handler.postDelayed(home, 800)
        } else stopWork()
    }

    private fun goHome() {
        val pkg = returning ?: return
        val id = windowId
        stopWork()
        if (!BridgeSend.available(app) || !app.enabled || app.source != pkg ||
            !app.settings.getBoolean(BridgeSend.HOME, true)) return
        var safe = false
        active { root ->
            if (root.packageName?.toString() != pkg || root.windowId != id || !foreground(id)) return@active
            scan(root, pkg) { nodes, parts ->
                val editor = parts.singleOrNull { it.editable }
                safe = editor != null && (editor.text.isEmpty() || nodes[parts.indexOf(editor)].isShowingHintText) &&
                    !SendRules.blocked(parts) && foreground(id)
            }
        }
        if (!safe) { BridgeSend.log("Home skipped · composer changed or draft still present"); return }
        if (performGlobalAction(GLOBAL_ACTION_HOME)) {
            homeUntil = now + 120_000L
            homeSource = pkg
            BridgeSend.log("Home requested once")
        } else BridgeSend.log("Home rejected")
    }
}
