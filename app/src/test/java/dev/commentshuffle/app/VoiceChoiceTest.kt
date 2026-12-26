package dev.commentshuffle.app

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class VoiceChoiceTest {
    private val local = VoiceChoice("local", Locale.UK, false, true, 200)
    private val online = VoiceChoice("online", Locale.US, true, true, 500)
    private val missing = VoiceChoice("missing", Locale.US, false, false, 500)
    private val japanese = VoiceChoice("ja", Locale.JAPAN, false, true, 400)

    @Test fun networkAndUninstalledVoicesAreExcludedEvenWhenPreferred() {
        assertTrue(offlineChoices(listOf(online, missing), online.name, Locale.US, Locale.US).isEmpty())
    }

    @Test fun matchesPreferredLanguageBeforeFallingBack() {
        val choices = offlineChoices(listOf(japanese, online, local, missing),
            online.name, Locale.US, Locale.JAPAN)
        assertEquals(listOf(local, japanese), choices)
    }

    @Test fun honorsInstalledPreferredVoice() {
        val better = local.copy(name = "another", quality = 500)
        assertEquals(local, offlineChoices(listOf(better, local), local.name, Locale.UK, Locale.US).first())
    }
}
