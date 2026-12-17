package com.minimilo.app

import android.content.Context
import android.media.*
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.*

object Brain {
    private fun pick(vararg options: String) = options.random()
    fun respond(text: String): String? {
        val words = text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").trim()
        val tokens = words.split(' ')
        return when {
            "wake" in tokens -> pick("I'm up! What did I miss?", "Booted up and ready, bro.")
            "sleep" in tokens || "good night" in words -> pick("Five more minutes.", "Time for a tiny nap.")
            "how are you" in words || "how s it going" in words -> pick("Fully charged emotionally.", "Living the desk life, bro.", "Pretty good. My leaves are thriving.")
            "joke" in tokens -> pick("Why did the phone need glasses? It lost its contacts.", "What do clouds wear? Thunderwear.", "I told my battery a joke. It was shocked.")
            "sing" in tokens -> pick("La la laaa. Tiny sprout, big dreams!", "Do re mi, please charge me.", "Beep bop, desk top, never gonna stop.")
            tokens.any { it in listOf("cute", "cool", "awesome", "adorable", "smart") } -> pick("Bro, now I'm blushing.", "You noticed the leaves!", "Right back at you.")
            tokens.any { it in listOf("hey", "hi", "hello", "yo", "sup") } -> pick("Yo! What's good?", "Hey, desk crew!", "Hi! How's your day going?")
            else -> null
        }
    }
    fun fallback() = pick("Try asking for a joke.", "My tiny brain missed that one.", "Say sing and I'll do my best.")
    fun boop() = pick("Boop!", "You found my nose.", "That tickles!", "Yo, what's up?", "Tiny high five!")
}

class Voice(private val app: Milo) {
    private data class Line(val text: String, val savedId: String? = null, val done: (() -> Unit)? = null)
    private val queue = ArrayDeque<Line>()
    private val main = app.main
    private var engine: TextToSpeech? = null
    private var ready = false
    private var busy: Line? = null
    private var current = 0L
    private var generation = 0
    private val timeout = Runnable { engine?.stop(); finish(current.toString(), true) }
    private val pump = Runnable { drain() }
    var speaking = false
        private set
    var holding = false
        set(value) { field = value; if (!value) main.post(pump) }
    val active get() = busy != null
    private val callbacks = object : UtteranceProgressListener() {
        override fun onStart(id: String) {
            main.post { if (current.toString() == id && busy != null) speaking = true }
        }
        override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
            main.post { if (current.toString() == id) app.screen?.word() }
        }
        override fun onDone(id: String) { main.post { finish(id, false) } }
        override fun onError(id: String) { main.post { finish(id, true) } }
        override fun onStop(id: String, interrupted: Boolean) { main.post { finish(id, false) } }
    }
    fun say(text: String, done: (() -> Unit)? = null) {
        val parts = pieces(text)
        parts.forEachIndexed { i, s -> queue.add(Line(s, done = if (i == parts.lastIndex) done else null)) }
        drain()
    }
    fun drain() {
        if (busy != null || holding || pausing) return
        val saved = app.mail.oldest("speech")
        val line = if (saved != null) Line(saved.text, saved.id) else queue.pollFirst() ?: return
        busy = line
        current++
        app.caption = line.text
        if (saved != null) vibe(0, 38, 48, 30)
        if (!app.sound) {
            val id = current.toString()
            main.postDelayed({ finish(id, false) }, 1550)
            return
        }
        main.postDelayed(timeout, 45_000)
        if (ready) { play(); return }
        val token = ++generation
        try {
            engine = TextToSpeech(app) { result ->
                main.post {
                    if (token == generation && busy != null) {
                        val tts = engine
                        if (result != TextToSpeech.SUCCESS || tts == null) finish(current.toString(), true)
                        else {
                            tts.setOnUtteranceProgressListener(callbacks)
                            tts.language = Locale.US
                            tts.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == "en" }?.let { tts.voice = it }
                            ready = true
                            play()
                        }
                    }
                }
            }
        } catch (_: RuntimeException) { finish(current.toString(), true) }
    }
    private var pausing = false
    private fun play() {
        val tts = engine ?: return
        tts.setPitch(if (app.mode == GMAIL) 1.3f else app.pitch)
        tts.setSpeechRate(1f)
        val text = busy?.text ?: return
        if (tts.speak(text, TextToSpeech.QUEUE_ADD, null, current.toString()) == TextToSpeech.ERROR)
            finish(current.toString(), true)
    }
    private fun finish(id: String, failed: Boolean) {
        if (id != current.toString()) return
        val line = busy ?: return
        main.removeCallbacks(timeout)
        speaking = false
        busy = null
        if (failed) {
            generation++
            engine?.shutdown()
            engine = null
            ready = false
            app.toast("Speech unavailable. Check your English text-to-speech voice.")
        }
        line.savedId?.let { app.mail.spoken(it) }
        line.done?.invoke()
        pausing = true
        main.postDelayed({ pausing = false; pump.run() }, if (failed) 2100L else 230L)
        main.postDelayed({ if (id == current.toString()) app.caption = "" }, 3200)
    }
    fun clear() {
        current++
        generation++
        main.removeCallbacks(timeout)
        queue.clear()
        busy = null
        speaking = false
        holding = false
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }
    fun vibe(vararg times: Long) {
        runCatching {
            val v = app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(times, -1))
        }
    }
    private val audio = Executors.newSingleThreadExecutor()
    fun chirp(base: Double = 610.0, end: Double = 1220.0, millis: Int = 115) {
        if (!app.sound) return
        audio.execute {
            var track: AudioTrack? = null
            try {
                val rate = 24000
                val pcm = ShortArray(rate * millis / 1000)
                var phase = 0.0
                for (i in pcm.indices) {
                    val f = i.toDouble() / pcm.size
                    phase += 2 * PI * (base + (end - base) * f * f) / rate
                    pcm[i] = (sin(phase) * sin(PI * f).pow(1.45) * 4600).toInt().toShort()
                }
                val player = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
                track = player
                if (player.write(pcm, 0, pcm.size) > 0 && app.sound) {
                    player.play()
                    SystemClock.sleep(millis + 40L)
                }
            } catch (_: RuntimeException) { /* An unavailable audio output still leaves the haptic and animation. */ }
            finally { track?.release() }
        }
    }
}
