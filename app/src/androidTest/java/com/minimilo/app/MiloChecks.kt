package com.minimilo.app

import android.app.*
import android.content.*
import android.os.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.*
import android.widget.TextView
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
    private fun screens(app: Milo) {
        stage("Launching the role picker")
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val a = awaitScreen(app)
        stage("Selecting Toy")
        ui {
            var view = find(a.window.decorView, "Toy mode")!!
            while (!view.isClickable) view = view.parent as View
            check(view.performClick())
            check(app.mode == TOY && find(a.window.decorView, "Find your Bridge") != null)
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
        app.settings.edit().putString("role", BRIDGE).putString("code", Transport.code()).commit()
        ui { again.recreate() }
        val bridge = awaitScreen(app, again)
        ui {
            check(find(bridge.window.decorView, "Send reply") != null)
            check(find(bridge.window.decorView, "Test bridge")!!.performClick())
            check(app.mail.count() == 1)
            bridge.finish()
        }
        waitForIdleSync()
        app.settings.edit().clear().commit()
        app.mail.clear()
    }
    private fun visibleFace(v: View): FaceView? {
        if (v is FaceView && v.isShown) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            visibleFace(v.getChildAt(i))?.let { return it }
        }
        return null
    }
}
