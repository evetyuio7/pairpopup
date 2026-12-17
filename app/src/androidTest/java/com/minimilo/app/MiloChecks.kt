package com.minimilo.app

import android.app.*
import android.content.*
import android.os.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.content.pm.PackageManager
import android.view.*
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import java.util.concurrent.atomic.AtomicInteger
import java.net.*
import java.util.concurrent.FutureTask
import kotlin.random.Random

/** Runs only in the separate instrumentation APK, on a fresh emulator. */
class MiloChecks : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val log = Bundle()
        try {
            check(targetContext.packageName == "com.minimilo.app")
            val app = targetContext.applicationContext as Milo
            check(app.mode.isEmpty()) { "Use a fresh test installation" }
            protocol(app)
            sendStatus(1, Bundle().apply { putString("check", "protocol(app) passed") })
            delivery(app)
            sendStatus(1, Bundle().apply { putString("check", "delivery(app) passed") })
            link()
            sendStatus(1, Bundle().apply { putString("check", "link() passed") })
            animation()
            sendStatus(1, Bundle().apply { putString("check", "animation() passed") })
            autoSendChecks(app)
            stage("Auto-send selection, privacy, expiry and one-shot checks passed")
            gmailProtocol(app)
            stage("Gmail encryption, simulated SMTP, reply fallback and three-minute timeout passed")
            screens(app)
            sendStatus(1, Bundle().apply { putString("check", "screens(app) passed") })
            log.putString("result", "MINI_MILO_PASS")
            finish(Activity.RESULT_OK, log)
        } catch (error: Throwable) {
            log.putString("failure", error.stackTraceToString())
            finish(Activity.RESULT_CANCELED, log)
        }
    }
    private fun protocol(app: Milo) {
        check(tagged("not tagged") == null && tagged("[[milotoyv1]] hi") == null)
        check(tagged("Muse: $TAG hello $TAG") == "hello")
        check(pieces("a".repeat(179) + "🌱" + "b".repeat(200)).joinToString("") == "a".repeat(179) + "🌱" + "b".repeat(200))
        val n = Notification()
        n.extras.putCharSequence(Notification.EXTRA_TEXT, "$TAG short")
        n.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, "$TAG full text")
        check(MuseListener.extract(n, 100L).single().first == "full text")
        n.extras.clear()
        val entries = arrayOf("one", "two").mapIndexed { i, text ->
            Bundle().apply { putCharSequence("text", TAG + text); putLong("time", 100L + i) }
        }.toTypedArray()
        n.extras.putParcelableArray(Notification.EXTRA_MESSAGES, entries)
        check(MuseListener.extract(n, 105L).map { it.first } == listOf("one", "two"))
        val db = app.mail
        check(db.queue("hello", false, true, now = 1000))
        check(!db.queue("hello", false, true, now = 30999))
        check(db.queue("hello", false, true, now = 31000))
        check(db.count() == 2)
        val first = db.oldest("out")!!
        db.sent(first.id)
        check(db.oldest("out")!!.id != first.id)
        db.clear()
        val m = Message(REPLY, "hello")
        check(db.receive(m) && !db.receive(m))
        db.spoken(m.id)
        check(!db.receive(m) && db.oldest("speech") == null)
        check(db.send("one") && db.send("two"))
        db.close()
        check(db.oldest("out")!!.text == "one")
        db.clear()
        check(Brain.respond("How are you?") != null)
        check(WifiLan.parse("127.3.2.120") != null && WifiLan.parse("256.0.0.1") == null)
        val seq = SequenceLock()
        val correct = listOf(1, 2, 3, 4, 5, 5, 5)
        check(correct.mapIndexed { i, step -> seq.accept(step, i * 300L) }.count { it } == 1)
        check(correct.mapIndexed { i, step -> seq.accept(step, i * 1000L) }.none { it })
        check(listOf(1, 2, 4, 3, 5, 5, 5).none { seq.accept(it, 20000) })
    }
    private fun delivery(app: Milo) {
        val bridge = Mail(app, "test-bridge.db")
        val toy = Mail(app, "test-toy.db")
        bridge.clear()
        toy.clear()
        toy.send("A question")
        bridge.queue("First reply", false)
        bridge.queue("Second reply", false)
        var received = 0
        var spoken = 0
        val first = toy.oldest("out")!!
        val question = packet(first, null)
        // Drop the first response, then retry the same request.
        bridge.bridgeExchange(question) { received++ }
        val retry = bridge.bridgeExchange(question) { received++ }
        val ack = toy.toyExchange(first, retry) { spoken++ }
        check(received == 1 && spoken == 1 && toy.count() == 0 && bridge.count() == 2)
        check(ack != null)
        // A process restart before the next poll loses the in-memory ACK only.
        toy.close()
        val ping = Message(PING)
        val replay = bridge.bridgeExchange(packet(ping, null)) { error("Unexpected user text") }
        check(toy.toyExchange(ping, replay) { spoken++ }?.id == ack.id && spoken == 1)
        val reply = bridge.bridgeExchange(packet(ping, ack)) { error("Unexpected user text") }
        val ack2 = toy.toyExchange(ping, reply) { spoken++ }
        check(toy.list("speech", 2, false).map { it.text } == listOf("First reply", "Second reply"))
        bridge.bridgeExchange(packet(ping, ack2)) { error("Unexpected user text") }
        check(bridge.count() == 0 && spoken == 2)
        bridge.close()
        toy.close()
    }
    private fun link() {
        val code = Transport.code()
        val challenge = ByteArray(24)
        val encoded = Transport.crypt(true, code, challenge, false, "test".toByteArray())
        check(runCatching { Transport.crypt(false, Transport.code(), challenge, false, encoded) }.isFailure)
        check(runCatching { Transport.crypt(false, code, challenge, true, encoded) }.isFailure)
        val addr = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 2, addr).use { server ->
            server.soTimeout = 4500
            val task = FutureTask<Unit> {
                server.accept().use { s ->
                    Transport.serve(s, code) {
                        val m = unpack(it).single()
                        check(m.type == USER && m.text == "Yo 🌱")
                        packet(m.ack(), Message(REPLY, "all good"))
                    }
                }
            }
            Thread(task).start()
            val m = Message(USER, "Yo 🌱")
            val response = Socket(addr, server.localPort).use { s -> unpack(Transport.client(s, code, packet(m, null))) }
            task.get()
            check(response.first().id == m.id && response.last().text == "all good")
        }
    }
    private fun animation() {
        val motion = Motion(Random(42))
        repeat(7350) {
            motion.advance(1f / 60f)
            check(motion.sx.value.isFinite() && motion.sy.value > 0f && motion.left.value.isFinite())
        }
        check(motion.mood == Mood.SLEEPY)
        check(motion.touch())
        motion.advance(.016f)
        check(motion.mood == Mood.WAKING)
        repeat(75) { motion.advance(.016f) }
        motion.boop(0f, 0f)
        motion.advance(.016f)
        check(motion.mood == Mood.SURPRISED)
        repeat(100) { motion.pet(1f); motion.advance(.016f) }
        check(motion.particles.pool.size == 52)
        check(motion.shake())
        motion.advance(.016f)
        check(motion.mood == Mood.DIZZY)
        repeat(160) { motion.advance(.016f) }
        motion.flip(true)
        motion.advance(.016f)
        check(motion.mood == Mood.INVERTED)
    }
    private fun autoSendChecks(app: Milo) {
        val expected = toyDraft("can you hear me")
        check(expected == "[Mini Milo] can you hear me" && toyDraft(expected) == expected)
        val box = Rect(0, 400, 250, 460)
        val field = Part(-1, box, text = expected, editable = true)
        val send = Part(-1, Rect(260, 410, 300, 450), description = "sEnD message", clickable = true)
        val icon = Part(-1, Rect(310, 420, 330, 440), clickable = true)
        val parent = Part(-1, Rect(340, 400, 388, 455), clickable = true)
        val child = Part(1, Rect(346, 406, 380, 450), text = "SEND")
        val logs = mutableListOf<String>()
        fun pick(vararg nodes: Part) = SendRules.choose(nodes.toList(), expected) { logs.add(it) }
        fun selected(vararg nodes: Part) = (pick(*nodes) as Decision.Ready).button
        check(selected(field, send, icon) == 1)
        val history = Part(-1, Rect(15, 5, 250, 55), text = "Can you send me that?", clickable = true)
        check(selected(field, history, icon) == 2)
        check(selected(field, parent, child, icon) == 1)
        check(selected(field, parent, icon) == 2)
        val inset = Part(-1, Rect(208, 422, 246, 458), clickable = true)
        val below = Part(-1, Rect(224, 467, 258, 502), clickable = true)
        val right = Part(-1, Rect(262, 402, 306, 446), clickable = true)
        check(selected(field, inset) == 1 && selected(field, below) == 1)
        check(selected(field, inset, right) == 2)
        check(selected(field, below, send) == 2)
        check(selected(field, Part(-1, box, text = "Send", clickable = true)) == 1)
        check(pick(field, Part(-1, box, text = "Send")) is Decision.Loading)
        check(logs.last().contains("found=yes · clickable=no"))
        check(pick(field, Part(-1, box, description = "Send", clickable = true, enabled = false), icon) is Decision.Loading)
        check(logs.last().contains("disabled"))
        check(pick(field, below, below) is Decision.Loading)
        check(pick(field, Part(-1, Rect(208, 640, 240, 670), clickable = true)) is Decision.Loading)
        check(pick(field, Part(-1, Rect(208, 100, 240, 160), clickable = true)) is Decision.Loading)
        for (label in listOf("mic", "Voice input", "Attach", "camera", "Plus")) {
            val barred = Part(-1, Rect(256, 419, 266, 429), description = label, clickable = true)
            check(selected(field, barred, icon) == 2)
        }
        check(pick(field, parent, Part(1, box, text = "Mic")) is Decision.Loading)
        check(pick(field, Part(-1, Rect(1, 410, 10, 440), clickable = true)) is Decision.Loading)
        check(pick(field, send, send) is Decision.Loading)
        check(pick(field, field, send) is Decision.Loading)
        for (wrapped in listOf(expected + " ", "x" + expected, expected.dropLast(1), "other [Mini Milo] text")) {
            check(selected(Part(-1, box, text = wrapped, editable = true), send) == 1)
            check(logs[logs.lastIndex-1].contains("exact=no · marker=yes"))
        }
        for (bad in listOf(expected.uppercase(), "unmarked", "", "[Mini Milo")) {
            check(pick(Part(-1, box, text = bad, editable = true), send) is Decision.Loading)
            check(logs[logs.lastIndex-1].contains("marker=no"))
        }
        check(pick(Part(-1, box, text = expected), send) is Decision.Loading)
        check(logs[logs.lastIndex-1].contains("Composer found=no"))
        val unrelated = Part(-1, box, text = "search", editable = true)
        check(selected(unrelated, field, send) == 2)
        check(logs[logs.lastIndex-1].contains("exact=yes · marker=yes"))
        check(SCAN_INTERVAL == 500L && SHARE_WINDOW == 10_000L)
        val delayed = ShareTicket("test.muse", expected, 0L)
        var attempts = 0
        var sent = 0
        for (ms in 100L..10_600L step SCAN_INTERVAL) {
            if (!delayed.live(ms)) continue
            attempts++
            val result = when {
                ms < 3100L -> pick(send)
                ms < 6100L -> pick(unrelated, send)
                ms < 9600L -> pick(field)
                else -> pick(field, below)
            }
            if (result is Decision.Ready) delayed.spend(ms) { sent++; true }
        }
        check(attempts == 20 && sent == 1)
        stage("Delayed draft, marker matching and bottom-right fallback passed")
        check(pick(field, send, Part(-1, box, kind = "android.app.AlertDialog")) is Decision.Manual)
        check(pick(field, send, Part(-1, box, password = true)) is Decision.Manual)
        check(pick(field, send, Part(-1, box, text = "Confirm payment", clickable = true)) is Decision.Manual)
        val dump = SendRules.dump(listOf(field, send, Part(-1, box, text = "Private chat", description = "Personal information")))
        check(!dump.contains(expected) && !dump.contains("Private chat") && !dump.contains("Personal information"))
        check(dump.contains("sEnD message") && dump.contains("editable=true") && dump.contains("bounds="))
        check(logs.none { it.contains(expected) })
        val first = ShareTicket("test.muse", expected, 100L)
        check(first.live(10_099) && !first.live(10_100))
        var clicks = 0
        check(!first.spend(10_100) { clicks++; true })
        val second = ShareTicket("test.muse", expected, 10_101)
        check(!second.spend(10_102) { clicks++; false })
        check(!second.spend(10_103) { clicks++; true } && clicks == 1)
        val third = ShareTicket("test.muse", expected, 10_104)
        check(third.spend(10_105) { clicks++; true })
        check(!third.spend(10_106) { clicks++; true } && clicks == 2)
        val cancelled = ShareTicket("test.muse", expected, 10_110)
        cancelled.cancel()
        check(!cancelled.spend(10_111) { clicks++; true } && clicks == 2)
        val service = app.packageManager.getServiceInfo(BridgeSend.component(app), PackageManager.MATCH_DISABLED_COMPONENTS)
        check(!service.enabled && service.permission == "android.permission.BIND_ACCESSIBILITY_SERVICE")
    }
    private fun find(v: View, label: String): View? {
        if (v is TextView && v.text.toString() == label) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), label)?.let { return it }
        return null
    }
    private fun stage(label: String) {
        sendStatus(1, Bundle().apply { putString("check", label) })
    }
    private fun <T> ui(read: () -> T): T {
        val task = FutureTask<T> { read() }
        runOnMainSync(task)
        return task.get()
    }
    private fun awaitScreen(app: Milo, old: MainActivity? = null): MainActivity {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val next = ui {
                app.screen?.takeIf { it !== old && !it.isFinishing && it.window.decorView.isLaidOut }
            }
            if (next != null) return next
            SystemClock.sleep(50)
        }
        error("Timed out waiting for a resumed Mini Milo screen")
    }
    private fun gmailProtocol(app: Milo) {
        val sample = GmailAccount("sample@example.org", "abcdefghijklmnop")
        val text = "a".repeat(39) + "🌱日本\n.\nMore text"
        check(GmailDelivery.subject(text) == "[Mini Milo] " + "a".repeat(39) + "🌱")
        val wire = java.io.StringWriter()
        val greeting = "220 ready\n250-local\n250 AUTH PLAIN\n"
        val response = greeting + "235 ok\n250 ok\n250 ok\n354 data\n250 queued\n"
        GmailDelivery.submit(sample, text, response.reader().buffered(), wire) { true }
        val output = wire.toString()
        check(output.contains("RCPT TO:<milo4545@muse.ai>\r\nDATA\r\n"))
        check(output.endsWith("\r\n.\r\nQUIT\r\n"))
        val raw = output.substringAfter("DATA\r\n")
        val encoded = raw.substringAfter("Subject: ").substringBefore("\r\nMIME-Version")
        val subject = encoded.split("\r\n ").joinToString("") {
            String(java.util.Base64.getDecoder().decode(it.removePrefix("=?UTF-8?B?").removeSuffix("?=")), Charsets.UTF_8)
        }
        check(subject == GmailDelivery.subject(text))
        val body = raw.substringAfter("\r\n\r\n").substringBefore("\r\n.\r\n")
        check(String(java.util.Base64.getMimeDecoder().decode(body), Charsets.UTF_8) == "[Mini Milo] $text")
        val rejected = java.io.StringWriter()
        val error = runCatching {
            GmailDelivery.submit(sample, text, (greeting + "535 auth\n").reader().buffered(), rejected) { true }
        }.exceptionOrNull()
        check(error is GmailRejected && error.code == 535 && !rejected.toString().contains("MAIL FROM"))
        check(runCatching { GmailAccount("a@example.org\r\nBcc: user@example.org", sample.password) }.isFailure)
        val vault = GmailVault(app)
        vault.save(sample)
        check(vault.configured && vault.read().address == sample.address && vault.read().password == sample.password)
        val prefs = app.getSharedPreferences("gmail_account", Context.MODE_PRIVATE)
        val sealed = prefs.all.toString()
        check(sample.address !in sealed && sample.password !in sealed)
        vault.save(sample)
        check(sealed != prefs.all.toString())
        val n = Notification()
        n.extras.putCharSequence(Notification.EXTRA_TITLE, "Milo <$MILO_EMAIL>")
        n.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, "Re: [Mini Milo] hi\nFirst line\nSecond line")
        check(GmailPreview.read(n) == "First line")
        n.extras.putCharSequence(Notification.EXTRA_TITLE, "$MILO_EMAIL.fake")
        n.extras.putCharSequence(Notification.EXTRA_TEXT, "$MILO_EMAIL fake")
        check(GmailPreview.read(n) == null)
        n.extras.putCharSequence(Notification.EXTRA_TITLE, MILO_EMAIL)
        n.flags = Notification.FLAG_GROUP_SUMMARY
        check(GmailPreview.read(n) == null)
        n.flags = 0
        val sent = AtomicInteger()
        var time = 1_000_000L
        val test = ui {
            app.configure(GMAIL, "", "", true)
            app.settings.edit().putBoolean("sound", false).putString("muse", "test.muse").apply()
            GmailMilo(app, { account, message, active ->
                check(active() && account.address == sample.address && message == "hello")
                sent.incrementAndGet()
                Unit
            }, { time }).also { it.send("hello") }
        }
        val end = SystemClock.elapsedRealtime() + 8000
        while (ui { test.busy } && SystemClock.elapsedRealtime() < end) SystemClock.sleep(25)
        ui {
            check(sent.get() == 1 && test.status == "sent to Milo" && !test.sad)
            time += 179_999
            test.resume()
            check(!test.sad)
            time++
            test.resume()
            check(test.sad && test.status == "Milo is thinking, check chat")
            val sad = Motion(Random(42)).apply { this.sad = true; advance(.016f) }
            check(sad.mood == Mood.SAD)
            val tagged = Notification().apply { extras.putCharSequence(Notification.EXTRA_TEXT, "$TAG Hello there") }
            test.notification("another.app", tagged, "x", time)
            check(test.sad)
            test.notification(GMAIL_PACKAGE, n, "fallback", time)
            test.notification("test.muse", tagged, "t", time)
            check(!test.sad && app.caption == "Hello there" && app.waitingUntil == 0L)
        }
        SystemClock.sleep(2100)
        ui {
            check(app.caption == "Hello there" && app.mail.oldest("speech") == null)
            time += 2_100
            test.send("hello")
        }
        val followUp = SystemClock.elapsedRealtime() + 8000
        while (ui { test.busy } && SystemClock.elapsedRealtime() < followUp) SystemClock.sleep(25)
        ui {
            check(sent.get() == 2 && test.status == "sent to Milo")
            test.notification(GMAIL_PACKAGE, n, "fallback2", time)
        }
        SystemClock.sleep(2100)
        ui {
            check(app.caption == "First line" && app.waitingUntil == 0L && !test.sad)
            test.leave()
            app.configure("", "", "", true)
        }
        vault.forget()
        check(!vault.configured && prefs.all.isEmpty())
        app.settings.edit().clear().commit()
    }
    private fun screens(app: Milo) {
        stage("Launching the role picker")
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val a = awaitScreen(app)
        stage("Selecting Toy")
        ui {
            check(find(a.window.decorView, "Gmail Milo") != null)
            var view = find(a.window.decorView, "Toy mode")!!
            while (!view.isClickable) view = view.parent as View
            check(view.performClick())
            check(app.mode == TOY && find(a.window.decorView, "Find your Bridge") != null)
            check(!BridgeSend.available(app) && BridgeSend.service == null)
            check(app.packageManager.getComponentEnabledSetting(BridgeSend.component(app)) !=
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            a.onBackPressed()
        }
        SystemClock.sleep(1000)
        stage("Drawing the live Toy view")
        // Capture only our own Toy content, without a second system display connection.
        val bmp = ui {
            val root = requireNotNull(a.findViewById<ViewGroup>(android.R.id.content))
            val face = visibleFace(root)
            check(root.isLaidOut && root.width > 0 && root.height > 0)
            check(face != null && face.isShown && face.a.time > 0f)
            Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also {
                root.draw(Canvas(it))
            }
        }
        try {
            app.openFileOutput("toy.png", 0).use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { bmp.recycle() }
        stage("Recreating Toy and checking the saved role")
        ui { a.recreate() }
        val again = awaitScreen(app, a)
        ui {
            check(app.mode == TOY && find(again.window.decorView, "Toy mode") == null)
            check(visibleFace(again.window.decorView) != null)
        }
        stage("Starting Bridge and checking the reply queue")
        ui {
            app.configure(BRIDGE, "", "", true)
            check(app.packageManager.getComponentEnabledSetting(BridgeSend.component(app)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            again.recreate()
        }
        val bridge = awaitScreen(app, again)
        ui {
            check(find(bridge.window.decorView, "Send reply") != null)
            check(find(bridge.window.decorView, "Test bridge")!!.performClick())
            check(app.mail.count() == 1)
            check(find(bridge.window.decorView, "Auto-send: on · accessibility: missing") != null)
            check(find(bridge.window.decorView, "Auto-send log") != null)
            check(find(bridge.window.decorView, "Service disconnected") != null)
            check(find(bridge.window.decorView, "Copy auto-send log") != null)
            check(find(bridge.window.decorView, "Show all events")!!.performClick())
            BridgeSend.notArmed(app, "Service disconnected")
            check(BridgeSend.summary().contains("Armed=no · Service disconnected"))
            BridgeSend.log("Muse tree (test)\nconfidential")
            check(!BridgeSend.summary().contains("confidential"))
            bridge.chooseMode()
            check(find(bridge.window.decorView, "Settings")!!.performClick())
            val auto = find(bridge.window.decorView, "Auto-send") as android.widget.Switch
            val home = find(bridge.window.decorView, "Home after sending") as android.widget.Switch
            check(auto.isChecked && home.isChecked && BridgeSend.available(app))
            auto.performClick()
            home.performClick()
            check(!BridgeSend.available(app) && !app.settings.getBoolean(BridgeSend.HOME, true))
            check(find(bridge.window.decorView, "Dump Muse node tree")!!.performClick())
            check(BridgeSend.service == null)
        }
        testComposer(bridge)
        ui {
            app.configure(GMAIL, "", "", true)
            check(app.packageManager.getComponentEnabledSetting(BridgeSend.component(app)) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            bridge.recreate()
        }
        val gmail = awaitScreen(app, bridge)
        ui {
            check(app.mode == GMAIL && !app.enabled && app.code.isEmpty() && !BridgeSend.available(app))
            check(visibleFace(gmail.window.decorView) != null && !gmail.openMuse(""))
            gmail.recognized("hello", false)
            check(app.mail.count() == 0 && app.gmail.status.contains("set up Gmail"))
            gmail.chooseMode()
            check(find(gmail.window.decorView, "Settings")!!.performClick())
        }
        waitForIdleSync()
        ui {
            val root = requireNotNull(gmail.findViewById<ViewGroup>(android.R.id.content))
            check(root.getChildAt(0) is androidx.compose.ui.platform.ComposeView)
            check(gmail.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            gmail.onBackPressed()
            check(visibleFace(gmail.window.decorView) != null)
            stage("Gmail saved mode, face, isolated routing and Compose settings passed")
            gmail.finish()
        }
        waitForIdleSync()
        app.settings.edit().clear().commit()
        app.mail.clear()
    }
    /** The only click goes to this test APK's local counter. No real Muse or service grant. */
    @Suppress("DEPRECATION")
    private fun testComposer(activity: MainActivity) {
        stage("Checking Android accessibility nodes in an isolated composer")
        val pkg = activity.packageName
        val draft = toyDraft("check")
        val clicks = AtomicInteger()
        val field = ui {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusableInTouchMode = true
            }
            val input = EditText(activity).apply {
                setSingleLine(true)
                showSoftInputOnFocus = false
                setText(draft)
            }
            row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Button(activity).apply {
                text = "Send"
                contentDescription = "Send message"
                setOnClickListener { clicks.incrementAndGet() }
            }, LinearLayout.LayoutParams(-2, -2))
            activity.setContentView(row)
            row.requestFocus()
            input
        }
        val automation = uiAutomation
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(150)
            val root = automation.rootInActiveWindow ?: continue
            try {
                if (root.packageName?.toString() != pkg) continue
                check(!ComposerNodes.inspect(root, "other.example") { _, _ -> error("Wrong package") })
                var checked = false
                ComposerNodes.inspect(root, pkg) { nodes, parts ->
                    val choice = SendRules.choose(parts, draft) {} as? Decision.Ready ?: return@inspect
                    val button = nodes[choice.button]
                    val editor = nodes[choice.editor]
                    if (button.contentDescription?.toString() != "Send message") return@inspect
                    fun press(arm: ShareTicket) = ComposerNodes.click(arm, root.windowId, editor, button, parts[choice.button])
                    val stale = ShareTicket(pkg, draft, SystemClock.elapsedRealtime())
                    ui { field.setText("marker removed") }
                    check(press(stale) == ClickResult.CHANGED && clicks.get() == 0)
                    ui { field.setText("Muse " + draft + "!") }
                    check(press(stale) == ClickResult.ACCEPTED)
                    check(press(stale) != ClickResult.ACCEPTED)
                    waitForIdleSync()
                    check(clicks.get() == 1)
                    checked = true
                }
                if (checked) {
                    stage("Live composer passed: untagged blocked, modified tagged text sent once")
                    return
                }
            } finally { root.recycle() }
        }
        error("Android test composer did not expose its editor and Send button")
    }
    private fun visibleFace(v: View): FaceView? {
        if (v is FaceView && v.isShown) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            visibleFace(v.getChildAt(i))?.let { return it }
        }
        return null
    }
}
