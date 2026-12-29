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

package me.proton.core.drive.audio.recording.data.repository

import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.audio.recording.domain.repository.TranscriptionLanguageRepository
import me.proton.core.drive.base.data.datastore.GetUserDataStore
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.util.kotlin.CoreLogger
import java.io.IOException
import java.util.Locale
import javax.inject.Inject

/**
 * Keeps the last used language as a BCP-47 tag in the user's DataStore. It only decides which
 * language is preselected, so a failure to read or store it is logged and otherwise ignored.
 */
class TranscriptionLanguageRepositoryImpl @Inject constructor(
    private val getUserDataStore: GetUserDataStore
) : TranscriptionLanguageRepository {

    override suspend fun getLastUsedLanguage(userId: UserId): Locale? = try {
        getUserDataStore(userId).data.first()[GetUserDataStore.Keys.audioRecordingTranscriptionLanguage]
            ?.let(Locale::forLanguageTag)
    } catch (e: IOException) {
        CoreLogger.w(LogTag.AUDIO_RECORDING, "Could not read the transcription language: ${e.javaClass.simpleName}")
        null
    }

    override suspend fun setLastUsedLanguage(userId: UserId, locale: Locale) {
        try {
            getUserDataStore(userId).edit { preferences ->
                preferences[GetUserDataStore.Keys.audioRecordingTranscriptionLanguage] = locale.toLanguageTag()
            }
        } catch (e: IOException) {
            CoreLogger.w(
                LogTag.AUDIO_RECORDING,
                "Could not store the transcription language: ${e.javaClass.simpleName}"
            )
        }
    }
}
