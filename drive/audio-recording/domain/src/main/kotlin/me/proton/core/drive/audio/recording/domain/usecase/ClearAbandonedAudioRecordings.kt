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
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.audio.recording.domain.entity.AUDIO_RECORDING_FOLDER
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.GetPermanentTempFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Deletes recordings that were neither saved nor discarded, for example because the app was killed,
 * once they are older than [ConfigurationProvider.audioRecordingMaxAge]. Only the user's
 * [AUDIO_RECORDING_FOLDER] is swept; files handed to the upload live elsewhere and belong to the
 * upload. It runs whatever the feature flag's state, so it never creates that folder: a user who
 * never recorded keeps no trace of the feature.
 */
class ClearAbandonedAudioRecordings @Inject constructor(
    private val getPermanentTempFolder: GetPermanentTempFolder,
    private val configurationProvider: ConfigurationProvider
) {

    suspend operator fun invoke(
        userId: UserId,
        now: TimestampMs = TimestampMs(),
        coroutineContext: CoroutineContext = Dispatchers.IO
    ): Result<Unit> = coRunCatchingException(coroutineContext) {
        val olderThan = now.value - configurationProvider.audioRecordingMaxAge.inWholeMilliseconds
        val abandoned = File(getPermanentTempFolder(userId), AUDIO_RECORDING_FOLDER)
            .listFiles { file -> file.isFile && file.lastModified() < olderThan }
            .orEmpty()
        if (abandoned.isNotEmpty()) {
            val deleted = abandoned.count { file -> file.delete() }
            CoreLogger.i(
                tag = LogTag.AUDIO_RECORDING,
                message = "Cleared $deleted of ${abandoned.size} abandoned recordings"
            )
        }
    }
}
