package dev.commentshuffle.app

import java.util.Locale

internal data class VoiceChoice(
    val name: String,
    val locale: Locale,
    val network: Boolean,
    val installed: Boolean,
    val quality: Int
)

/** Prefer the user's selected voice and language, with a strictly offline fallback. */
internal fun offlineChoices(
    choices: List<VoiceChoice>,
    preferredName: String?,
    preferredLocale: Locale,
    deviceLocale: Locale
): List<VoiceChoice> =
    choices.filter { it.installed && !it.network }
        .sortedWith(
            compareByDescending<VoiceChoice> { it.name == preferredName }
                .thenByDescending { it.locale == preferredLocale }
                .thenByDescending { it.locale.language == preferredLocale.language }
                .thenByDescending { it.locale == deviceLocale }
                .thenByDescending { it.locale.language == deviceLocale.language }
                .thenByDescending { it.quality }
                .thenBy { it.name }
        )
