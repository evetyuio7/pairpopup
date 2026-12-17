package com.minimilo.app

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.widget.*
import java.util.Locale
import kotlin.math.*

class MainActivity : ComponentActivity() {
    private val app get() = application as Milo
    private val motion = Motion()
    private val dictation by lazy { Dictation(this, app) }
    private val sensors by lazy { Tilt(this, motion, app.voice) }
    val wake by lazy { WakeMeter(app) { if (visible && face != null) awaken() } }
    private val secret by lazy { SecretTouch(this) }
    private var face: FaceView? = null
    private var visible = false
    private var panel = ""
    private var update: (() -> Unit)? = null
    private var pendingForce = false
    private var lastPet = 0L
    private var lastLine = 0L
    val activeBridge get() = visible && panel == BRIDGE
    private val refresh = object : Runnable {
        override fun run() {
            if (!visible) return
            update?.invoke()
            app.main.postDelayed(this, if (face != null) 160 else 650)
        }
    }
    private val frameVoice = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!visible || face == null) return
            motion.listening = dictation.listening
            motion.thinking = app.waitingUntil > SystemClock.elapsedRealtime() || (panel == GMAIL && app.gmail.sending)
            motion.sad = panel == GMAIL && app.gmail.sad
            motion.talking = app.voice.speaking
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (app.mode.isEmpty()) chooseMode() else home()
    }
    override fun onResume() {
        super.onResume()
        visible = true
        app.screen = this
        app.discoverMuse()
        app.connect()
        if (app.mode == GMAIL) app.gmail.resume()
        if (app.mode == TOY || app.mode == GMAIL) app.voice.drain()
        resumeFace()
        app.main.removeCallbacks(refresh)
        app.main.post(refresh)
    }
    private fun resumeFace() {
        if (face == null || !visible) return
        sensors.start()
        face?.play()
        Choreographer.getInstance().removeFrameCallback(frameVoice)
        Choreographer.getInstance().postFrameCallback(frameVoice)
        immersive(true)
    }
    private fun stopFace() {
        face?.pause()
        Choreographer.getInstance().removeFrameCallback(frameVoice)
        sensors.stop()
        dictation.cancel()
        wake.stop()
    }
    override fun onPause() {
        visible = false
        if (app.screen === this) app.screen = null
        app.main.removeCallbacks(refresh)
        stopFace()
        super.onPause()
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && face != null) immersive(true)
    }
    private fun immersive(on: Boolean) {
        window.decorView.systemUiVisibility = if (on) View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE else View.SYSTEM_UI_FLAG_VISIBLE
    }
    private fun switch(next: String) {
        if (face != null) stopFace()
        face = null
        update = null
        panel = next
        immersive(next == TOY || next == GMAIL)
        window.setFlags(if (next == TOY) 0 else WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        currentFocus?.let { getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(it.windowToken, 0) }
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (panel != "choose" && secret.observe(event)) return true
        return super.dispatchTouchEvent(event)
    }
    override fun onBackPressed() {
        if (panel != app.mode && app.mode.isNotEmpty()) home() else super.onBackPressed()
    }
    private fun home() {
        when (app.mode) {
            TOY, GMAIL -> toy()
            BRIDGE -> bridge()
            else -> chooseMode()
        }
    }
    private fun confirm(title: String, text: String, onYes: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(text).setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ -> onYes() }.show()
    }
    fun chooseMode() {
        switch("choose")
        val body = page("Mini Milo", "Choose a mode")
        body.note("Use Gmail Milo on one phone, or pair Toy and Bridge over Wi-Fi. This phone remembers your choice.", 16)
        fun select(role: String) {
            if (role == app.mode) { home(); return }
            val applyChoice: () -> Unit = {
                app.configure(role, if (role == BRIDGE) Transport.code() else "", "", true)
                when (role) {
                    TOY -> pairing()
                    GMAIL -> gmailSettings()
                    else -> { home(); notifyPermission() }
                }
            }
            if (app.mode.isEmpty()) applyChoice()
            else confirm("Change this phone’s role?", "This clears its pairing, message history and pending deliveries.", applyChoice)
        }
        body.role(true) { select(TOY) }
        body.role(false) { select(BRIDGE) }
        body.role(true, gmail = true) { select(GMAIL) }
        if (app.mode.isNotEmpty()) {
            body.action("Settings") { settings(fromSecret = true) }
            body.action("Back") { home() }
        }
    }
    private fun notifyPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 8)
    }
    private fun pairing() {
        switch("pair")
        val body = page("Toy setup", "Find your Bridge")
        body.note("Open Bridge mode on your main phone. Enter the code it shows, then keep both phones on the same Wi-Fi.", 16)
        body.section("Pairing code")
        val code = body.input(if (app.code.isEmpty()) "4 groups of 4 characters" else "Leave blank to keep this pairing")
        code.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        body.section("Bridge IP · optional")
        val ip = body.input("Automatic discovery", app.settings.getString("ip", "").orEmpty())
        ip.inputType = InputType.TYPE_CLASS_PHONE
        body.action("Connect", true) {
            val key = code.text.toString().uppercase(Locale.ROOT).filterNot { it.isWhitespace() || it == '-' }.ifEmpty { app.code }
            val host = ip.text.toString().trim()
            if (key.length != 16 || key.any { it !in Transport.ALPHABET }) { code.error = "Check the 16 characters"; return@action }
            if (host.isNotBlank() && WifiLan.parse(host) == null) { ip.error = "Use the IPv4 address on Bridge"; return@action }
            val changing = app.code.isNotEmpty() && key != app.code
            val join: () -> Unit = { app.configure(TOY, key, host, changing); home(); notifyPermission() }
            if (changing && app.paired) confirm("Replace pairing?", "Pending messages for the previous Bridge will be cleared.", join)
            else join()
        }
        body.action(if (app.code.isEmpty()) "Use Toy offline" else "Back to Toy") { home(); notifyPermission() }
        body.note("Hold Milo to open settings. Tap the mic for voice input or double-tap the face for Muse.")
    }
    private fun bridge() {
        switch(BRIDGE)
        val body = page("Mini Milo   /   Bridge", "Bridge")
        val state = body.card()
        val link = state.note("", 20, MINT, 0)
        val ip = state.note("")
        val code = state.note("", 21, PEACH, 12).apply { typeface = android.graphics.Typeface.MONOSPACE }
        val hint = state.note("")
        val capture = body.note("", 14, SOFT, 16)
        val autoSend = body.note("", 13, SOFT, 5)
        val refreshLog = BridgeSend.statusLog(body, app)
        body.action("Notification access") { access() }
        body.section("Send to Toy")
        val reply = body.input("Write or paste a reply", multi = true)
        body.action("Send reply", true) {
            if (app.mail.queue(reply.text.toString(), false)) { reply.text.clear(); app.toast("Reply queued") }
            else reply.error = "Enter a reply first"
        }
        body.action("Test bridge") { testBridge() }
        body.section("From Toy")
        val share = body.note("")
        val list = body.put(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }, 0)
        body.action("Settings") { settings() }
        body.setOnLongClickListener { settings(); true }
        var previous = "none"
        update = {
            val count = app.mail.count()
            link.text = if (app.enabled) app.status else "Link paused"
            ip.text = (app.address.ifEmpty { "No Wi-Fi address yet" }) + "   ·   $count queued"
            code.visibility = if (app.paired) View.GONE else View.VISIBLE
            code.text = if (app.paired) "" else app.code.chunked(4).joinToString(" ")
            hint.text = if (app.paired) "Paired with Toy" else "Enter this code on Toy. It disappears when connected."
            capture.text = accessLabel()
            autoSend.text = BridgeSend.status(app)
            refreshLog()
            share.text = app.lastShare.ifEmpty { "Dictated messages will appear here." }
            val messages = app.mail.list("history")
            val latest = messages.firstOrNull()?.id.orEmpty()
            if (latest != previous) {
                previous = latest
                list.removeAllViews()
                for (m in messages) {
                    val card = list.card()
                    card.note(m.text.ifEmpty { "Request to open Muse" }, 17, TEXT).setTextIsSelectable(true)
                    card.action(if (m.text.isBlank()) "Open Muse" else "Share with Muse") {
                        if (m.text.isNotBlank()) BridgeSend.notArmed(app, "Manual inbox share")
                        openMuse(m.text)
                    }
                    if (m.text.isNotBlank()) card.action("Copy message") {
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Toy message", m.text))
                        app.toast("Copied")
                    }
                }
            }
        }
        update?.invoke()
    }
    fun openMuse(text: String): Boolean {
        if (app.mode == GMAIL) return false
        val target = app.museIntent(text)
        if (target == null) {
            app.toast(if (app.museIntent("") == null) "Muse app is not installed" else "Copy the text and open Muse to paste it.")
            return false
        }
        return try { startActivity(target); true } catch (_: RuntimeException) { app.toast("Could not open Muse"); false }
    }
    private fun accessLabel(): String {
        val access = if (MuseListener.granted(this)) "Notification access granted" else "Notification access off"
        return access + if (app.source.isBlank()) "  ·  Muse not found" else "  ·  Muse selected"
    }
    private fun access() {
        val detail = if (app.mode == GMAIL)
            "Android grants broad notification access. Gmail Milo reads aloud replies tagged $TAG from your selected Muse app and previews from $MILO_EMAIL in Gmail."
        else "Android grants broad notification access. Mini Milo filters for the selected Muse app and only uses text after $TAG. Tagged replies may be spoken aloud."
        confirm("Read Milo replies?", detail) {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                .onFailure { app.toast("Open notification access in system settings.") }
        }
    }
    private fun gmailSettings() {
        switch("gmail-settings")
        val access = mutableStateOf(accessLabel())
        update = { access.value = accessLabel() }
        setContentView(ComposeView(this).apply {
            setContent { GmailSettings(app, access.value, { this@MainActivity.access() }, { chooseSource() }, { home() }) }
        })
    }
    private fun settings(fromSecret: Boolean = false) {
        if (app.mode == GMAIL) { gmailSettings(); return }
        switch("settings")
        val body = page("Mini Milo", "Settings")
        body.action(if (app.mode == TOY) "Return to Toy" else "Return to Bridge", true) { home() }
        val sendPanel = if (fromSecret && app.mode == BRIDGE) BridgeSend.controls(body, app) else null
        body.section("Wi-Fi")
        val state = body.note("")
        if (app.mode == TOY) body.action("Pair or edit Bridge IP") { pairing() }
        else body.action("New pairing code") {
            confirm("Reset Bridge?", "This removes the current pairing, history and queued replies.") {
                app.configure(BRIDGE, Transport.code(), "", true)
                home()
            }
        }
        if (app.code.isNotEmpty()) body.action(if (app.enabled) "Pause link" else "Resume link") {
            if (app.enabled) app.pauseLink() else {
                app.settings.edit().putBoolean("link", true).apply(); app.connect(); notifyPermission()
            }
            settings(fromSecret)
        }
        body.action("Test bridge") { testBridge() }
        body.section("Voice")
        body.toggle("Sound and speech", app.sound) {
            app.settings.edit().putBoolean("sound", it).apply()
            if (!it) app.voice.clear()
        }
        val pitch = body.note("Pitch    " + "%.2f".format(app.pitch))
        body.put(SeekBar(this).apply {
            max = 100; progress = ((app.pitch - .75f) * 100).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, n: Int, user: Boolean) {
                    val value = .75f + n / 100f
                    pitch.text = "Pitch    " + "%.2f".format(value)
                    app.settings.edit().putFloat("pitch", value).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        })
        if (app.mode == TOY) {
            body.toggle("Double-tap opens Muse on Bridge", app.settings.getBoolean("tapLaunch", false)) {
                app.settings.edit().putBoolean("tapLaunch", it).apply()
            }
            body.note("When off, double-tap dictates to Bridge. The mic handles local commands first.")
            body.toggle("Wake on sound", app.settings.getBoolean("wake", false)) {
                app.settings.edit().putBoolean("wake", it).apply()
                if (it && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 9)
            }
            body.note("Measures volume only while the sleepy face is visible. Audio is discarded immediately.")
            body.toggle("Allow system speech fallback", app.settings.getBoolean("systemSpeech", false)) {
                app.settings.edit().putBoolean("systemSpeech", it).apply()
            }
            body.note("If on-device recognition is missing, the system provider may use the network.")
            body.action("Type a message") { home(); typed(false) }
        } else body.toggle("Open Muse when Bridge is visible", app.settings.getBoolean("auto", true)) {
            app.settings.edit().putBoolean("auto", it).apply()
        }
        body.section("Muse")
        val access = body.note("")
        body.note("Only $TAG replies from the selected app are read aloud. The tag is removed.")
        body.toggle("Capture tagged replies", app.settings.getBoolean("capture", true)) {
            app.settings.edit().putBoolean("capture", it).apply()
        }
        body.action("Grant notification access") { access() }
        body.action("Choose Muse app") { chooseSource() }
        body.action("Notification permission") {
            if (Build.VERSION.SDK_INT >= 33 && !app.notices.areNotificationsEnabled()) notifyPermission()
            else runCatching { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
        }
        update = {
            state.text = (if (app.enabled) app.status else if (app.code.isBlank()) "Local only" else "Link paused") +
                "   ·   ${app.mail.count()} queued"
            access.text = accessLabel() + "\n" + app.source
            sendPanel?.invoke()
        }
        update?.invoke()
    }
    private fun chooseSource() {
        val pm = packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName && (it.loadLabel(pm).contains("Muse", true) ||
                it.activityInfo.packageName.contains("muse", true)) }.distinctBy { it.activityInfo.packageName }
        if (apps.isEmpty()) { app.toast("Muse app is not installed"); return }
        val labels = apps.map { it.loadLabel(pm).toString() + "\n" + it.activityInfo.packageName }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Select Muse").setItems(labels) { _, index ->
            app.settings.edit().putString("muse", apps[index].activityInfo.packageName).apply()
        }.show()
    }
    private fun testBridge() {
        val line = "Yo! Mini Milo here. Your voice test sounds great!"
        if (app.mode == BRIDGE) {
            app.mail.queue(line, false)
            app.toast("Sample queued for Toy")
        } else {
            home()
            app.mail.queue(line, true)
            app.newSpeech()
        }
    }

    private fun toy() {
        val gmail = app.mode == GMAIL
        switch(if (gmail) GMAIL else TOY)
        fun ready(): Boolean {
            if (!gmail) return true
            if (!app.gmail.configured) { gmailSettings(); return false }
            if (app.gmail.busy) { app.toast("Please wait for the current operation."); return false }
            return true
        }
        val root = FrameLayout(this).apply { setBackgroundColor(NIGHT) }
        val v = FaceView(this, motion)
        face = v
        v.contentDescription = "Mini Milo. Tap to boop, stroke to pet or hold for settings."
        root.addView(v, FrameLayout.LayoutParams(-1, -1))
        val status = label("", 12, SOFT, true).apply { gravity = Gravity.CENTER; letterSpacing = .08f }
        root.addView(status, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(40) })
        val mic = ImageButton(this).apply {
            setImageResource(R.drawable.mic)
            contentDescription = "Talk to Milo"
            background = box(MINT, 40)
            setOnClickListener { if (ready()) { awaken(); dictation.begin(false) } }
            setOnLongClickListener { if (ready()) typed(false); true }
        }
        val caption = label("", 15, TEXT).apply { gravity = Gravity.CENTER; maxLines = 3 }
        if (gmail) {
            caption.background = box(CARD, 21, EDGE)
            caption.setPadding(dp(16), dp(10), dp(16), dp(10))
            caption.maxLines = 5
        }
        root.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(26), 0, dp(26), dp(124)) })
        root.addView(mic, FrameLayout.LayoutParams(dp(66), dp(66), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = dp(36) })
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            private var stroke = 0f
            override fun onDown(e: MotionEvent): Boolean { stroke = 0f; awaken(); return true }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (face !== v || !visible || dictation.listening) return true
                v.boop(e.x, e.y)
                app.voice.vibe(0, 27)
                app.voice.chirp()
                if (!app.voice.active) app.voice.say(Brain.boop())
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (face !== v || !visible) return true
                if (gmail) {
                    if (ready()) dictation.begin(false)
                    return true
                }
                if (app.code.isNotBlank() && app.settings.getBoolean("tapLaunch", false)) {
                    app.mail.send(""); app.toast("Muse request queued")
                } else if (app.code.isBlank() && app.museIntent("") == null) {
                    app.voice.say("Muse app is not installed")
                } else if (app.code.isBlank()) openMuse("")
                else dictation.begin(true)
                return true
            }
            override fun onLongPress(e: MotionEvent) { if (face === v && visible) settings() }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (!v.onHead(e2.x, e2.y) || dictation.listening) return false
                stroke += hypot(dx, dy)
                val now = SystemClock.elapsedRealtime()
                if (stroke > dp(40) && now - lastPet >= 145) {
                    motion.pet((-dx / max(1f, abs(dx))).coerceIn(-1f, 1f))
                    stroke = 0f
                    app.voice.vibe(0, 14, 25, 18, 28, 12)
                    if (now - lastPet > 540) app.voice.chirp(440.0, 810.0, 155)
                    if (now - lastLine > 5000 && !app.voice.active && (0..5).random() == 0) {
                        app.voice.say(listOf("Hehe, that tickles!", "More pets, please!", "Oh, that's the spot.").random())
                        lastLine = now
                    }
                    lastPet = now
                }
                return true
            }
        })
        v.setOnTouchListener { _, e -> detector.onTouchEvent(e) }
        v.setOnLongClickListener { settings(); true }
        setContentView(root)
        resumeFace()
        var wasListening = false
        var prevStatus = ""
        update = {
            val listening = dictation.listening
            val info = when {
                listening -> "Listening…"
                motion.mood == Mood.SLEEPY -> ""
                gmail -> "Gmail Milo"
                app.code.isEmpty() -> "Mini Milo"
                !app.enabled -> "Link paused"
                app.status == "Connected" -> "●   Connected"
                else -> app.status
            }
            if (prevStatus != info) {
                status.text = info
                status.setTextColor(if (listening || app.status == "Connected") MINT else SOFT)
                prevStatus = info
            }
            if (listening != wasListening) {
                mic.background = box(if (listening) PEACH else MINT, 40)
                mic.contentDescription = if (listening) "Cancel listening" else "Talk to Milo"
                wasListening = listening
            }
            val line = when {
                listening -> "Go ahead, I’m listening…"
                gmail && (app.gmail.sending || app.gmail.sad) && !app.voice.active -> app.gmail.status
                app.caption.isNotBlank() -> app.caption
                gmail && !app.gmail.configured -> "Tap the mic to set up Gmail"
                gmail && app.gmail.status.isNotBlank() -> app.gmail.status
                gmail -> ""
                motion.thinking && app.status != "Connected" -> "Queued for Bridge"
                motion.thinking -> "Waiting for Milo…"
                else -> ""
            }
            if (caption.text != line) caption.text = line
            if (gmail) caption.visibility = if (line.isEmpty()) View.INVISIBLE else View.VISIBLE
            if (!gmail && motion.mood == Mood.SLEEPY && app.settings.getBoolean("wake", false) && !listening && !app.voice.active) wake.start()
            else wake.stop()
        }
        update?.invoke()
    }
    private fun awaken() {
        wake.stop()
        if (motion.touch()) app.voice.chirp(380.0, 1000.0, 240)
    }
    fun onReply() { dictation.cancel(); awaken() }
    fun word() { motion.word() }
    fun askMic(force: Boolean) {
        pendingForce = force
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (requestCode == 7 && face != null) {
            if (ok) dictation.begin(pendingForce) else typed(pendingForce)
        }
        if (requestCode == 9 && !ok) { app.settings.edit().putBoolean("wake", false).apply(); settings() }
    }
    fun confirmSpeech(force: Boolean) {
        AlertDialog.Builder(this).setTitle("On-device speech unavailable")
            .setMessage("The system recognizer will be asked to work offline, but it may use its network service. You can type instead.")
            .setPositiveButton("Allow system speech") { _, _ ->
                app.settings.edit().putBoolean("systemSpeech", true).apply()
                dictation.begin(force)
            }.setNegativeButton("Type") { _, _ -> typed(force) }.show()
    }
    fun typed(force: Boolean) {
        if (isFinishing || isDestroyed) return
        val field = EditText(this).apply { hint = "Message"; maxLines = 4 }
        AlertDialog.Builder(this).setTitle("Talk to Milo").setView(field)
            .setPositiveButton("Send") { _, _ ->
                val value = field.text.toString().trim()
                if (value.isNotEmpty()) recognized(value, force)
            }.setNegativeButton("Cancel", null).show()
    }
    fun recognized(text: String, force: Boolean) {
        awaken()
        if (app.mode == GMAIL) {
            if (panel == GMAIL) app.gmail.send(text)
            return
        }
        val local = Brain.respond(text)
        if (app.code.isNotBlank() && (force || local == null)) {
            if (text.length > 2048) { app.toast("Please use a shorter message"); return }
            app.mail.send(text)
            app.waitingUntil = SystemClock.elapsedRealtime() + 90_000
            app.caption = ""
        } else {
            if (text.contains("sing", true)) motion.particles.emit(Fleck.NOTE, 112f, -140f, 4)
            app.voice.say(local ?: Brain.fallback()) {
                if (Regex("\\bsleep\\b|good night", RegexOption.IGNORE_CASE).containsMatchIn(text)) motion.sleep()
            }
        }
    }
}
