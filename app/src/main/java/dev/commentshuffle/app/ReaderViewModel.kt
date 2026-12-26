package dev.commentshuffle.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel

internal class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    var input by mutableStateOf("")
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var playback by mutableStateOf(Playback())
        private set
    var voice by mutableStateOf<VoiceStatus>(VoiceStatus.Loading)
        private set

    private val speech = AndroidSpeech(application) { voice = it }
    private val session = ReadingSession(speech, speech) { playback = it }

    init {
        speech.initialize(session)
    }

    fun edit(value: String) {
        if (playback.running || value == input) return
        input = value
        session.reset()
    }

    fun changeSpeed(rate: Float) {
        session.speed = rate
        speed = session.speed
    }

    fun read() {
        if (voice is VoiceStatus.Available && !playback.running) session.start(input)
    }

    fun stop() = session.stop()

    fun clear() {
        session.reset()
        input = ""
    }

    fun retry() {
        if (playback.running) return
        if (playback.phase == Phase.FAILED) session.reset()
        speech.initialize(session)
    }

    override fun onCleared() {
        session.stop()
        speech.close()
        super.onCleared()
    }
}
