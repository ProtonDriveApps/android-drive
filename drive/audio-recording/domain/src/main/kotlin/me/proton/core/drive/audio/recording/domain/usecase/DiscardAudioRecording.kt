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
import me.proton.core.drive.base.domain.usecase.GetPermanentTempFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Deletes a recording that is not saved. Only files directly in the user's [AUDIO_RECORDING_FOLDER]
 * are deleted; any other file is refused. A file that no longer exists counts as deleted.
 */
class DiscardAudioRecording @Inject constructor(
    private val getPermanentTempFolder: GetPermanentTempFolder
) {

    suspend operator fun invoke(
        userId: UserId,
        file: File,
        coroutineContext: CoroutineContext = Dispatchers.IO
    ): Result<Unit> = coRunCatchingException(coroutineContext) {
        val folder = getPermanentTempFolder(userId, AUDIO_RECORDING_FOLDER).canonicalFile
        require(file.canonicalFile.parentFile == folder) { "Not a recording" }
        if (file.exists() && !file.delete()) {
            throw IOException("Could not delete the recording")
        }
    }
}
