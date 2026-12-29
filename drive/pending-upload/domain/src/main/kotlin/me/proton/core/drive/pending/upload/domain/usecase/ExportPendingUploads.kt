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
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadExportDestination
import me.proton.core.drive.pending.upload.domain.manager.PendingUploadExportManager
import javax.inject.Inject

class ExportPendingUploads @Inject constructor(
    private val manager: PendingUploadExportManager,
) {

    suspend operator fun invoke(
        userId: UserId,
        ids: Collection<String>,
        destination: PendingUploadExportDestination,
    ): Result<Unit> = coRunCatchingException {
        val distinctIds = ids.distinct()
        require(distinctIds.isNotEmpty()) { "Nothing to export" }
        require(destination is PendingUploadExportDestination.Folder || distinctIds.size == 1) {
            "A document receives a single file"
        }
        manager.export(userId, distinctIds, destination)
    }
}
