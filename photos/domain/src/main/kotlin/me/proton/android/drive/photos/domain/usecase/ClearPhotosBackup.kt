/*
 * Copyright (c) 2023 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.photos.domain.usecase

import me.proton.core.drive.backup.domain.usecase.DeleteFolders
import me.proton.core.drive.backup.domain.usecase.FinishEnqueuedFilesAsCancelled
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import javax.inject.Inject

class ClearPhotosBackup @Inject constructor(
    private val finishEnqueuedFilesAsCancelled: FinishEnqueuedFilesAsCancelled,
    private val deleteFolders: DeleteFolders,
) {
    suspend operator fun invoke(folderId: FolderId) = coRunCatchingException {
        // Only logging: turning backup off must not fail because of it.
        finishEnqueuedFilesAsCancelled(folderId).getOrNull(LogTag.BACKUP, "Cannot log queued files as cancelled")
        deleteFolders(folderId).getOrThrow()
    }
}
