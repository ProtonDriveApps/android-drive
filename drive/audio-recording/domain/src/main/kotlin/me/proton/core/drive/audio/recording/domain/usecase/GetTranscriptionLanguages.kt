/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Core.
 *
 * Proton Core is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Core is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Core.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.core.drive.audio.recording.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguages
import me.proton.core.drive.audio.recording.domain.provider.AudioTranscriber
import me.proton.core.drive.audio.recording.domain.repository.TranscriptionLanguageRepository
import me.proton.core.drive.base.domain.util.coRunCatchingException
import java.util.Locale
import javax.inject.Inject

/**
 * The languages the device can transcribe, with the one to preselect: the language the user last
 * transcribed in, else [appLocale] matched by language and region, then by language and script
 * (Traditional Chinese in Hong Kong is `zh-Hant-HK`), then by language alone, else the first.
 */
class GetTranscriptionLanguages @Inject constructor(
    private val audioTranscriber: AudioTranscriber,
    private val transcriptionLanguageRepository: TranscriptionLanguageRepository
) {

    suspend operator fun invoke(userId: UserId, appLocale: Locale): Result<TranscriptionLanguages> =
        coRunCatchingException {
            val languages = audioTranscriber.getLanguages()
            TranscriptionLanguages(
                languages = languages,
                preselected = languages.lastUsed(userId)
                    ?: languages.firstOrNull { language -> language.locale.isSameLanguageAndRegion(appLocale) }
                    ?: languages.firstOrNull { language -> language.locale.isSameLanguageAndScript(appLocale) }
                    ?: languages.firstOrNull { language -> language.locale.language == appLocale.language }
                    ?: languages.firstOrNull()
            )
        }

    private suspend fun List<TranscriptionLanguage>.lastUsed(userId: UserId): TranscriptionLanguage? {
        if (isEmpty()) return null
        val lastUsed = transcriptionLanguageRepository.getLastUsedLanguage(userId) ?: return null
        return firstOrNull { language -> language.locale == lastUsed }
    }

    private fun Locale.isSameLanguageAndRegion(other: Locale) =
        language == other.language && country.isNotEmpty() && country == other.country

    private fun Locale.isSameLanguageAndScript(other: Locale) =
        language == other.language && script.isNotEmpty() && script == other.script
}
