package dev.commentshuffle.app

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ReadingSessionTest {
    private data class Call(val text: String, val speed: Float, val id: String)

    private class Fake(private val limit: Int = 4000) : SpeechOutput, PauseTimer {
        override val maxLength get() = limit
        val calls = mutableListOf<Call>()
        val delays = mutableListOf<Long>()
        var pending: (() -> Unit)? = null
        var stops = 0
        var reject = false

        override fun speak(text: String, speed: Float, id: String): Boolean {
            check(text.length <= limit && text.isNotBlank())
            calls += Call(text, speed, id)
            return !reject
        }

        override fun stop() { stops++ }

        override fun schedule(milliseconds: Long, action: () -> Unit): () -> Unit {
            check(pending == null)
            delays += milliseconds
            pending = action
            return { pending = null }
        }

        fun advance() {
            val next = checkNotNull(pending)
            pending = null
            next()
        }
    }

    private val fake = Fake()
    private val reader = ReadingSession(fake, fake, Random(27)) {}
    private val lastId get() = fake.calls.last().id

    @Test fun trimsAndIgnoresOnlyBlankLines() {
        assertEquals(listOf("one", "one", "two", "続き"),
            commentsFrom("\n one  \r\n \t\n one\r two \r続き\n"))
        reader.start("\t \r\n \n")
        assertTrue(fake.calls.isEmpty())
        assertEquals(Playback(), reader.playback)
    }

    @Test fun shuffledOrderIsExactlyTheSpokenOrderIncludingDuplicates() {
        val input = listOf("apple", "pear", "apple", "melon", "mango", "orange")
        reader.start(input.joinToString("\n"))
        val order = reader.playback.order
        assertEquals(input.shuffled(Random(27)), order)
        assertEquals(input.sorted(), order.sorted())
        order.forEachIndexed { i, text ->
            assertEquals(i + 1, fake.calls.size)
            assertEquals(text, fake.calls.last().text)
            val id = lastId
            assertNull(reader.playback.speakingIndex)
            reader.started(id)
            assertEquals(i, reader.playback.speakingIndex)
            reader.finished(id)
            reader.finished(id)
            assertNull(reader.playback.speakingIndex)
            assertEquals(i + 1, reader.playback.completed)
            if (i < order.lastIndex) {
                assertEquals(Phase.GAP, reader.playback.phase)
                fake.advance()
            }
        }
        assertEquals(Phase.FINISHED, reader.playback.phase)
        assertEquals(order, fake.calls.map { it.text })
        assertEquals(List(order.size - 1) { 450L }, fake.delays)
        assertNull(fake.pending)
    }

    @Test fun manySessionsArePermutationsAndNotFixed() {
        val lines = (1..30).map { "Comment $it" }
        val orders = mutableSetOf<List<String>>()
        repeat(50) {
            reader.start(lines.joinToString("\n"))
            orders.add(reader.playback.order)
            assertEquals(lines.sorted(), reader.playback.order.sorted())
            reader.stop()
        }
        assertTrue(orders.size > 1)
    }

    @Test fun ignoresDoubleStartAndLateCallbacksAfterStop() {
        reader.start("first\nsecond")
        val oldId = lastId
        reader.start("ignore me")
        assertEquals(1, fake.calls.size)
        reader.started(oldId)
        reader.stop()
        assertEquals(1, fake.stops)
        assertEquals(Phase.STOPPED, reader.playback.phase)
        reader.start("new")
        val newId = lastId
        reader.started(oldId)
        reader.failed(oldId)
        reader.finished(oldId)
        assertEquals(Phase.STARTING, reader.playback.phase)
        reader.started(newId)
        assertEquals(0, reader.playback.speakingIndex)
        reader.finished(newId)
        assertEquals(Phase.FINISHED, reader.playback.phase)
        assertEquals(2, fake.calls.size)
    }

    @Test fun clearCancelsPauseEvenIfOldTimerWasAlreadyDispatched() {
        reader.start("A\nB")
        reader.finished(lastId)
        val late = checkNotNull(fake.pending)
        reader.reset()
        assertEquals(Playback(), reader.playback)
        assertNull(fake.pending)
        reader.start("C\nD")
        reader.finished(lastId)
        late()
        assertEquals(2, fake.calls.size)
        fake.advance()
        assertEquals(3, fake.calls.size)
    }

    @Test fun clearWhileSpeakingCannotRestart() {
        reader.start("first\nsecond")
        val id = lastId
        reader.started(id)
        reader.reset()
        reader.finished(id)
        assertEquals(1, fake.stops)
        assertNull(fake.pending)
        assertEquals(Playback(), reader.playback)
    }

    @Test fun speedChangesAffectNextCommentAndStayInRange() {
        reader.speed = 0.1f
        reader.start("a\nb\nc")
        reader.speed = 1.4f
        reader.finished(lastId)
        fake.advance()
        reader.speed = 2.5f
        reader.finished(lastId)
        fake.advance()
        assertEquals(listOf(0.5f, 1.4f, 2f), fake.calls.map { it.speed })
    }

    @Test fun longLinesUseOneHighlightAndNoInternalPause() {
        val output = Fake(9)
        val session = ReadingSession(output, output) {}
        val text = "12345678🎶abc defghi 面白い 🟢 keep going"
        session.start(text)
        repeat(20) {
            if (session.playback.running) {
                val id = output.calls.last().id
                session.started(id)
                assertEquals(0, session.playback.speakingIndex)
                session.finished(id)
            }
        }
        assertEquals(text, output.calls.joinToString("") { it.text })
        assertTrue(output.calls.none { it.text.last().isHighSurrogate() || it.text.first().isLowSurrogate() })
        assertTrue(output.delays.isEmpty())
        assertEquals(1, session.playback.completed)
        assertEquals(Phase.FINISHED, session.playback.phase)
    }

    @Test fun engineRejectionAndCallbackFailureNeverAdvanceQueue() {
        fake.reject = true
        reader.start("A\nB")
        assertEquals(Phase.FAILED, reader.playback.phase)
        assertEquals(0, reader.playback.completed)
        fake.reject = false
        reader.start("A\nB")
        reader.started(lastId)
        reader.failed(lastId)
        reader.finished(lastId)
        assertEquals(Phase.FAILED, reader.playback.phase)
        assertNull(fake.pending)
        assertEquals(2, fake.calls.size)
    }
}
