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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_FOLDER
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionProgress
import me.proton.core.drive.audio.recording.domain.provider.AudioTranscriber
import me.proton.core.drive.audio.recording.domain.repository.TranscriptionLanguageRepository
import me.proton.core.drive.base.domain.usecase.GetPermanentTempFolder
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Transcribes the recording [File] in a language and stores that language as the last used one
 * before transcribing. Only files directly in the user's [AUDIO_RECORDING_FOLDER] are transcribed:
 * any other file fails the flow with an `IllegalArgumentException` before anything is stored. Otherwise
 * the flow follows the contract of [AudioTranscriber].
 */
class TranscribeAudioRecording @Inject constructor(
    private val getPermanentTempFolder: GetPermanentTempFolder,
    private val transcriptionLanguageRepository: TranscriptionLanguageRepository,
    private val audioTranscriber: AudioTranscriber
) {

    operator fun invoke(
        userId: UserId,
        file: File,
        language: TranscriptionLanguage,
        coroutineContext: CoroutineContext = Dispatchers.IO
    ): Flow<TranscriptionProgress> = flow {
        require(isRecording(userId, file, coroutineContext)) { "Not a recording" }
        transcriptionLanguageRepository.setLastUsedLanguage(userId, language.locale)
        emitAll(audioTranscriber.transcribe(file, language))
    }

    private suspend fun isRecording(
        userId: UserId,
        file: File,
        coroutineContext: CoroutineContext
    ) = withContext(coroutineContext) {
        val folder = getPermanentTempFolder(userId, AUDIO_RECORDING_FOLDER, coroutineContext).canonicalFile
        file.canonicalFile.parentFile == folder
    }
}
