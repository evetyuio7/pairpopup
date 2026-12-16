package com.minimilo.app

import android.Manifest
import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.hardware.*
import android.media.*
import android.os.*
import android.speech.*
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.*

/** All seven actions share one five-second deadline. Partial sequences have no visible state. */
class SequenceLock {
    private val order = intArrayOf(1, 2, 3, 4, 5, 5, 5)
    private var start = 0L
    private var index = 0
    fun taps(now: Long) = index >= 4 && now - start <= 5000
    fun reset() { index = 0 }
    fun accept(step: Int, now: Long): Boolean {
        if (now - start > 5000) reset()
        if (step != order[index]) { reset(); return false }
        if (index == 0) start = now
        if (++index < order.size) return false
        reset()
        return true
    }
}

class SecretTouch(private val page: MainActivity) {
    private val sequence = SequenceLock()
    private var x = 0f
    private var y = 0f
    private var maxMove = 0f
    private var eat = false
    private val slop = ViewConfiguration.get(page).scaledTouchSlop * 2
    private val threshold = 58 * page.resources.displayMetrics.density
    fun observe(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = e.x; y = e.y; maxMove = 0f
                eat = sequence.taps(e.eventTime)
            }
            MotionEvent.ACTION_MOVE -> maxMove = max(maxMove, hypot(e.x - x, e.y - y))
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> sequence.reset()
            MotionEvent.ACTION_UP -> {
                val dx = e.x - x
                val dy = e.y - y
                val action = when {
                    abs(dx) > threshold && abs(dx) > 1.35f * abs(dy) -> if (dx > 0) 1 else 2
                    abs(dy) > threshold && abs(dy) > 1.35f * abs(dx) -> if (dy < 0) 3 else 4
                    max(maxMove, hypot(dx, dy)) < slop && e.eventTime - e.downTime <= 320 -> 5
                    else -> 0
                }
                if (sequence.accept(action, e.eventTime)) page.chooseMode()
            }
        }
        return eat
    }
}

class Tilt(private val page: Activity, private val motion: Motion, private val voice: Voice) : SensorEventListener {
    private val sensors = page.getSystemService(SensorManager::class.java)
    private var gx = 0f
    private var gy = 9.8f
    private var gz = 0f
    private var lastSpike = 0L
    private var lastFlip = -5000L
    private var samples = 0
    fun start() {
        samples = 0
        for (type in intArrayOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE))
            sensors.getDefaultSensor(type)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }
    fun stop() { sensors.unregisterListener(this) }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            motion.gyro = (.7f * motion.gyro - .3f * v[2]).coerceIn(-3f, 3f)
            return
        }
        val dx = v[0] - gx
        val dy = v[1] - gy
        val dz = v[2] - gz
        gx += dx * .16f; gy += dy * .16f; gz += dz * .16f
        motion.gravityX = (-gx / 9.81f).coerceIn(-1f, 1f)
        motion.gravityY = (gz / 9.81f).coerceIn(-1f, 1f)
        if (++samples < 14) return
        val now = SystemClock.elapsedRealtime()
        if (dx * dx + dy * dy + dz * dz > 183f) {
            val gap = now - lastSpike
            if (gap > 90) lastSpike = now
            if (gap in 91L..520L && motion.shake()) {
                voice.vibe(0, 52, 48, 42, 34, 63)
                if (!motion.listening) voice.say("Whoa, whoa! Dizzy!")
            }
        }
        val upside = if (motion.inverted) gy < -3.5f else gy < -7.25f
        if (motion.flip(upside) && now - lastFlip > 3400) {
            lastFlip = now
            if (!motion.listening) voice.say("Hey, I'm upside down!")
        }
    }
}

class Dictation(private val page: MainActivity, private val app: Milo) : RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private var forceBridge = false
    val listening get() = recognizer != null
    private val timeout = Runnable { if (listening) onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) }

    fun begin(force: Boolean) {
        if (listening) { cancel(); return }
        if (app.voice.active) { app.toast("Let Milo finish speaking first"); return }
        if (page.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            page.askMic(force)
            return
        }
        page.wake.stop()
        forceBridge = force
        try {
            val local = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(page)
            if (!local && !SpeechRecognizer.isRecognitionAvailable(page)) {
                page.typed(force)
                return
            }
            if (!local && !app.settings.getBoolean("systemSpeech", false)) {
                page.confirmSpeech(force)
                return
            }
            val engine = if (Build.VERSION.SDK_INT >= 31 && local) SpeechRecognizer.createOnDeviceSpeechRecognizer(page)
                else SpeechRecognizer.createSpeechRecognizer(page)
            recognizer = engine
            app.voice.holding = true
            engine.setRecognitionListener(this)
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
            app.main.postDelayed(timeout, 16000)
        } catch (_: RuntimeException) { cancel(); page.typed(force) }
    }
    fun cancel() {
        app.main.removeCallbacks(timeout)
        val old = recognizer ?: return
        recognizer = null
        runCatching { old.cancel(); old.destroy() }
        app.voice.holding = false
    }
    override fun onResults(results: Bundle) {
        if (!listening) return
        val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
        cancel()
        if (text.isNotEmpty()) page.recognized(text, forceBridge) else app.toast("I missed that. Tap to try again.")
    }
    override fun onError(error: Int) {
        if (!listening) return
        cancel()
        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            app.toast("I didn't catch that. Try again.")
        else { app.toast("Voice input unavailable. You can type instead."); page.typed(forceBridge) }
    }
    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onPartialResults(results: Bundle?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}

/** Optional sound wake. Run only with the sleepy face on screen and microphone permission. */
class WakeMeter(private val app: Milo, private val wake: () -> Unit) {
    @Volatile private var token = 0
    @Volatile private var recording = false
    private var retryAt = 0L
    fun stop() { if (recording) token++ }
    fun start() {
        if (recording || SystemClock.elapsedRealtime() < retryAt ||
            app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        recording = true
        val ticket = ++token
        Thread({
            var recorder: AudioRecord? = null
            try {
                val mono = AudioFormat.CHANNEL_IN_MONO
                val pcm = AudioFormat.ENCODING_PCM_16BIT
                val size = max(4096, AudioRecord.getMinBufferSize(16000, mono, pcm))
                val audio = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, mono, pcm, size)
                recorder = audio
                audio.startRecording()
                val block = ShortArray(640)
                var peaks = 0
                while (ticket == token) {
                    val n = audio.read(block, 0, block.size)
                    if (n <= 0) break
                    var power = 0.0
                    for (i in 0 until n) power += block[i].toDouble() * block[i]
                    peaks = if (power / n > 950.0 * 950.0) peaks + 1 else 0
                    if (peaks >= 2) {
                        app.main.post { if (ticket == token) wake() }
                        break
                    }
                }
            } catch (_: RuntimeException) { /* Mic may be occupied by another app. */ }
            finally {
                runCatching { recorder?.stop() }
                recorder?.release()
                retryAt = SystemClock.elapsedRealtime() + 1500
                recording = false
            }
        }, "Milo sound level").start()
    }
}
