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

package me.proton.core.drive.pending.upload.domain.usecase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.provider.FileUriProvider
import me.proton.core.drive.base.domain.usecase.GetCacheTempFolder
import me.proton.core.drive.base.domain.usecase.GetPendingUploadFolder
import me.proton.core.drive.base.domain.usecase.GetPermanentTempFolder
import me.proton.core.drive.pending.upload.domain.entity.LegacyCopy
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import java.io.File
import javax.inject.Inject

class GetLegacyCopy @Inject constructor(
    private val getCacheTempFolder: GetCacheTempFolder,
    private val getPermanentTempFolder: GetPermanentTempFolder,
    private val getPendingUploadFolder: GetPendingUploadFolder,
    private val fileUriProvider: FileUriProvider
) {

    suspend operator fun invoke(userId: UserId, uriString: String): LegacyCopy? = withContext(Dispatchers.IO) {
        val file = fileUriProvider.file(uriString)?.canonicalOrNull() ?: return@withContext null
        if (!file.isFile) return@withContext null
        val origin = when {
            file isInside getPendingUploadFolder(userId) -> return@withContext null
            file isInside File(getPermanentTempFolder(userId), LEGACY_AUDIO_RECORDING_UPLOAD_FOLDER) ->
                PendingUpload.Origin.AUDIO_RECORDING
            file isInside getPermanentTempFolder(userId) -> PendingUpload.Origin.SCAN
            file isInside getCacheTempFolder(userId) -> PendingUpload.Origin.UNKNOWN
            else -> return@withContext null
        }
        LegacyCopy(userId, file, origin)
    }

    private infix fun File.isInside(folder: File): Boolean {
        val canonicalFolder = folder.canonicalOrNull() ?: return false
        return generateSequence(parentFile) { parent -> parent.parentFile }.any { parent -> parent == canonicalFolder }
    }

    private fun File.canonicalOrNull(): File? = runCatching { canonicalFile }.getOrNull()

    private companion object {
        const val LEGACY_AUDIO_RECORDING_UPLOAD_FOLDER = "audio_recording_upload"
    }
}
