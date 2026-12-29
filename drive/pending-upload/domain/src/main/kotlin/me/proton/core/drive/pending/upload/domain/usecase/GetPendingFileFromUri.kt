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

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.provider.FileUriProvider
import me.proton.core.drive.base.domain.usecase.GetPendingUploadFolder
import me.proton.core.drive.pending.upload.domain.entity.PendingFile
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import java.io.File
import java.util.UUID
import javax.inject.Inject

class GetPendingFileFromUri @Inject constructor(
    private val getPendingUploadFolder: GetPendingUploadFolder,
    private val fileUriProvider: FileUriProvider
) {

    suspend operator fun invoke(userId: UserId, uriString: String): PendingFile? {
        val file = fileUriProvider.file(uriString) ?: return null
        val id = file.parentFile?.name ?: return null
        if (!id.isCanonicalUuid || PendingFileName.decode(file.name).isFailure) return null
        val folder = File(getPendingUploadFolder(userId).canonicalOrNull() ?: return null, id)
        val expected = File(folder, file.name)
        return if (file.canonicalOrNull() == expected) PendingFile(userId, id, folder, expected) else null
    }

    private fun File.canonicalOrNull(): File? = runCatching { canonicalFile }.getOrNull()

    private val String.isCanonicalUuid: Boolean
        get() = runCatching { UUID.fromString(this).toString() == this }.getOrDefault(false)
}
