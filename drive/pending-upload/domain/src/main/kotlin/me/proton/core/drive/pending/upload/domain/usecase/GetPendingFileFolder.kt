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
import me.proton.core.drive.base.domain.usecase.GetPendingUploadFolder
import java.io.File
import java.util.UUID
import javax.inject.Inject

class GetPendingFileFolder @Inject constructor(
    private val getPendingUploadFolder: GetPendingUploadFolder,
) {

    suspend operator fun invoke(userId: UserId, id: String): File {
        require(id.isPendingUploadId) { "Invalid pending upload id" }
        return File(getPendingUploadFolder(userId), id)
    }
}

internal val String.isPendingUploadId: Boolean
    get() = runCatching { UUID.fromString(this).toString() == this }.getOrDefault(false)
