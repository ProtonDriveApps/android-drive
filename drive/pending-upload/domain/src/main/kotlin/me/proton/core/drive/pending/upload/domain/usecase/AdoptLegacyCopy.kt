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
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import javax.inject.Inject

class AdoptLegacyCopy @Inject constructor(
    private val getLegacyCopy: GetLegacyCopy,
    private val addPendingFileFromFile: AddPendingFileFromFile,
    private val getPendingFile: GetPendingFile
) {

    suspend operator fun invoke(
        userId: UserId,
        uriString: String,
        name: String?,
        destination: FolderId?,
        origin: PendingUpload.Origin? = null
    ): Result<PendingUpload?> = coRunCatchingException(Dispatchers.IO) {
        val legacyCopy = getLegacyCopy(userId, uriString) ?: return@coRunCatchingException null
        val lastModified = legacyCopy.file.lastModified().takeIf { time -> time > 0 }
        addPendingFileFromFile(
            userId = userId,
            file = legacyCopy.file,
            name = name ?: legacyCopy.file.name,
            origin = origin ?: legacyCopy.origin,
            destination = destination
        ).getOrElse { error ->
            if (legacyCopy.file.exists()) throw error
            null
        }?.also { pendingUpload ->
            lastModified?.let { time -> getPendingFile(pendingUpload).setLastModified(time) }
        }
    }
}
