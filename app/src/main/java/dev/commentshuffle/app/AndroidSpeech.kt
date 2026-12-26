package dev.commentshuffle.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

internal sealed interface VoiceStatus {
    data object Loading : VoiceStatus
    data class Available(val language: String) : VoiceStatus
    data class Unavailable(val help: String) : VoiceStatus
}

/** Owned by the ViewModel. Uses the application context, never an Activity. */
internal class AndroidSpeech(
    context: Context,
    private val onStatus: (VoiceStatus) -> Unit
) : SpeechOutput, PauseTimer {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var generation = 0L
    private var cancelTimeout: (() -> Unit)? = null
    private var ready = false
    private var closed = false
    override val maxLength: Int get() = TextToSpeech.getMaxSpeechInputLength()

    override fun schedule(milliseconds: Long, action: () -> Unit): () -> Unit {
        val task = Runnable { if (!closed) action() }
        main.postDelayed(task, milliseconds)
        return { main.removeCallbacks(task) }
    }

    fun initialize(session: ReadingSession) {
        if (closed) return
        release()
        val attempt = generation
        onStatus(VoiceStatus.Loading)
        cancelTimeout = schedule(15_000L) {
            if (generation == attempt && !ready) unavailable(INIT_ERROR)
        }
        try {
            engine = TextToSpeech(app) { status ->
                // An engine may invoke the listener before its constructor returns.
                main.post {
                    if (closed || attempt != generation) return@post
                    cancelTimeout?.invoke()
                    cancelTimeout = null
                    val tts = engine
                    if (status != TextToSpeech.SUCCESS || tts == null) {
                        unavailable(INIT_ERROR)
                        return@post
                    }
                    try {
                        val language = configureVoice(tts)
                        if (language == null) {
                            unavailable(VOICE_ERROR)
                        } else if (tts.setOnUtteranceProgressListener(
                                callbacks(attempt, session)
                            ) != TextToSpeech.SUCCESS
                        ) {
                            unavailable(INIT_ERROR)
                        } else {
                            ready = true
                            onStatus(VoiceStatus.Available(language))
                        }
                    } catch (_: RuntimeException) {
                        unavailable(INIT_ERROR)
                    }
                }
            }
        } catch (_: RuntimeException) {
            unavailable(INIT_ERROR)
        }
    }

    private fun configureVoice(tts: TextToSpeech): String? {
        val preferred = tts.voice ?: tts.defaultVoice
        val all = (tts.voices.orEmpty() + listOfNotNull(preferred)).associateBy { it.name }
        val ranked = offlineChoices(
            all.values.map { voice ->
                VoiceChoice(
                    name = voice.name,
                    locale = voice.locale,
                    network = voice.isNetworkConnectionRequired,
                    installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty(),
                    quality = voice.quality
                )
            },
            preferred?.name,
            preferred?.locale ?: Locale.getDefault(),
            Locale.getDefault()
        )
        for (candidate in ranked) {
            val voice = all.getValue(candidate.name)
            if (tts.setVoice(voice) == TextToSpeech.SUCCESS) {
                val selected = tts.voice ?: continue
                if (!selected.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in selected.features.orEmpty()
                ) {
                    return selected.locale.displayName.ifBlank { selected.name }
                }
            }
        }
        return null
    }

    private fun callbacks(attempt: Long, session: ReadingSession) =
        object : UtteranceProgressListener() {
            private fun deliver(id: String?, event: (String) -> Unit) {
                if (id == null) return
                main.post { if (!closed && generation == attempt) event(id) }
            }

            override fun onStart(utteranceId: String?) = deliver(utteranceId, session::started)
            override fun onDone(utteranceId: String?) = deliver(utteranceId, session::finished)

            @Deprecated("Older engines can still use this callback")
            override fun onError(utteranceId: String?) = deliver(utteranceId, session::failed)
            override fun onError(utteranceId: String?, errorCode: Int) =
                deliver(utteranceId, session::failed)
            override fun onStop(utteranceId: String?, interrupted: Boolean) =
                deliver(utteranceId, session::failed)
        }

    override fun speak(text: String, speed: Float, id: String): Boolean {
        val tts = engine ?: return false
        if (!ready || closed) return false
        return try {
            tts.setSpeechRate(speed) == TextToSpeech.SUCCESS &&
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun stop() {
        runCatching { engine?.stop() }
    }

    private fun unavailable(help: String) {
        release()
        onStatus(VoiceStatus.Unavailable(help))
    }

    private fun release() {
        generation++
        ready = false
        cancelTimeout?.invoke()
        cancelTimeout = null
        val old = engine
        engine = null
        runCatching { old?.stop() }
        runCatching { old?.shutdown() }
    }

    fun close() {
        closed = true
        release()
        main.removeCallbacksAndMessages(null)
    }

    private companion object {
        const val INIT_ERROR = "Couldn’t start speech. Check your phone’s text-to-speech engine, then retry."
        const val VOICE_ERROR = "No offline voice is available. Install a voice in your phone’s text-to-speech settings, then retry."
    }
}
