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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.usecase.DeleteUploadBulk
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLinks
import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import me.proton.core.drive.pending.upload.domain.manager.PendingUploadDeletions
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.upload.domain.usecase.CancelUploadFile
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class DeletePendingUploads @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val getPendingFileUri: GetPendingFileUri,
    private val deleteUploadBulk: DeleteUploadBulk,
    private val getUploadFileLinks: GetUploadFileLinks,
    private val cancelUploadFile: CancelUploadFile,
    private val pendingFileSystem: PendingFileSystem,
    private val pendingUploadDeletions: PendingUploadDeletions,
    private val announcePendingUploadsResolved: AnnouncePendingUploadsResolved,
) {

    suspend operator fun invoke(
        userId: UserId,
        ids: Set<String>,
        coroutineContext: CoroutineContext = Dispatchers.IO,
    ): Result<Unit> = coRunCatchingException(coroutineContext) {
        pendingUploadDeletions.during(userId, ids) {
            val folders = ids.associateWith { id -> getPendingFileFolder(userId, id) }
            cancelLiveUploads(userId, ids)
            withContext(NonCancellable) {
                val deletedIds = folders.filterValues { folder -> pendingFileSystem.deleteRecursively(folder) }.keys
                repository.delete(userId, deletedIds)
                announcePendingUploadsResolved(userId, deletedIds)
                if (deletedIds.size < ids.size) {
                    throw IOException("Cannot delete ${ids.size - deletedIds.size} pending files")
                }
            }
        }
    }

    private suspend fun cancelLiveUploads(userId: UserId, ids: Set<String>) {
        val uriStrings = repository.getPendingUploads(userId, ids)
            .map { pendingUpload -> getPendingFileUri(pendingUpload) }
            .toSet()
        if (uriStrings.isEmpty()) return
        deleteUploadBulk(userId, uriStrings.toList()).getOrThrow()
        getUploadFileLinks(userId).first()
            .filter { uploadFileLink -> uploadFileLink.uriString in uriStrings }
            .filter { uploadFileLink -> uploadFileLink.state != UploadState.CLEANUP }
            .forEach { uploadFileLink -> cancelUploadFile(uploadFileLink).getOrThrow() }
    }
}
