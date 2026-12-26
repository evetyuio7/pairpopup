package dev.commentshuffle.app

import kotlin.random.Random

internal fun commentsFrom(text: String): List<String> =
    text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

/** Retains each character and avoids separating the two halves of a supplementary character. */
internal fun speechParts(text: String, limit: Int): List<String> {
    require(limit >= 2)
    if (text.length <= limit) return listOf(text)
    val result = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + limit, text.length)
        if (end < text.length) {
            if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
            val boundary = (end - 1 downTo start + limit / 2).firstOrNull { text[it].isWhitespace() }
            if (boundary != null) end = boundary + 1
        }
        result += text.substring(start, end)
        start = end
    }
    return result
}

internal enum class Phase { IDLE, STARTING, SPEAKING, GAP, STOPPED, FINISHED, FAILED }

internal data class Playback(
    val order: List<String> = emptyList(),
    val completed: Int = 0,
    val phase: Phase = Phase.IDLE
) {
    val running: Boolean
        get() = phase == Phase.STARTING || phase == Phase.SPEAKING || phase == Phase.GAP
    val speakingIndex: Int?
        get() = if (phase == Phase.SPEAKING) completed else null
}

internal interface SpeechOutput {
    val maxLength: Int
    fun speak(text: String, speed: Float, id: String): Boolean
    fun stop()
}

internal fun interface PauseTimer {
    /** Returns a function that cancels the pending callback. */
    fun schedule(milliseconds: Long, action: () -> Unit): () -> Unit
}

/**
 * Single-threaded. The driver delivers TTS callbacks on the main thread.
 * Only one utterance is outstanding, and its ID is never reused across runs.
 */
internal class ReadingSession(
    private val output: SpeechOutput,
    private val timer: PauseTimer,
    private val random: Random = Random.Default,
    private val onUpdate: (Playback) -> Unit
) {
    var playback = Playback()
        private set(value) {
            field = value
            onUpdate(value)
        }
    var speed = 1f
        set(value) { field = value.coerceIn(0.5f, 2f) }

    private var sequence = 0L
    private var pendingId: String? = null
    private var cancelPause: (() -> Unit)? = null
    private var parts: List<String> = emptyList()
    private var partIndex = 0

    fun start(input: String) {
        if (playback.running) return
        val lines = commentsFrom(input)
        if (lines.isEmpty()) {
            reset()
            return
        }
        playback = Playback(order = lines.shuffled(random), phase = Phase.STARTING)
        beginLine()
    }

    private fun beginLine() {
        parts = speechParts(playback.order[playback.completed], output.maxLength)
            .filterNot { it.isBlank() }
        partIndex = 0
        playback = playback.copy(phase = Phase.STARTING)
        submitPart()
    }

    private fun submitPart() {
        val id = (++sequence).toString()
        pendingId = id
        if (!output.speak(parts[partIndex], speed, id)) failed(id)
    }

    fun started(id: String) {
        if (id == pendingId) playback = playback.copy(phase = Phase.SPEAKING)
    }

    fun finished(id: String) {
        if (id != pendingId) return
        pendingId = null
        if (++partIndex < parts.size) {
            submitPart()
            return
        }
        parts = emptyList()
        val count = playback.completed + 1
        if (count == playback.order.size) {
            playback = playback.copy(completed = count, phase = Phase.FINISHED)
            return
        }
        playback = playback.copy(completed = count, phase = Phase.GAP)
        val ticket = ++sequence
        cancelPause = timer.schedule(450L) {
            if (sequence == ticket && playback.phase == Phase.GAP) {
                cancelPause = null
                beginLine()
            }
        }
    }

    fun failed(id: String) {
        if (id == pendingId) halt(Phase.FAILED)
    }

    fun stop() {
        if (playback.running) halt(Phase.STOPPED)
    }

    private fun halt(phase: Phase) {
        ++sequence
        pendingId = null
        cancelPause?.invoke()
        cancelPause = null
        parts = emptyList()
        playback = playback.copy(phase = phase)
        output.stop()
    }

    fun reset() {
        stop()
        if (playback != Playback()) playback = Playback()
    }
}
