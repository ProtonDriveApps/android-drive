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
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.nodeUid
import me.proton.core.drive.drivelink.upload.domain.entity.Notifications
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linktrash.domain.usecase.IsLinkOrAnyAncestorTrashed
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.entity.UploadAgainResult
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import javax.inject.Inject

class UploadPendingFilesAgain @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getDecryptedDriveLink: GetDecryptedDriveLink,
    private val isLinkOrAnyAncestorTrashed: IsLinkOrAnyAncestorTrashed,
    private val uploadPendingFiles: UploadPendingFiles,
) {

    suspend operator fun invoke(
        userId: UserId,
        ids: Set<String>,
        notifications: Notifications = Notifications.TurnedOn,
    ): Result<UploadAgainResult> = coRunCatchingException {
        val started = mutableSetOf<String>()
        val withoutDestination = mutableSetOf<String>()
        var error: Throwable? = null
        repository.getPendingUploads(userId, ids)
            .filter { pendingUpload -> pendingUpload.isComplete }
            .sortedWith(compareBy<PendingUpload>({ it.createdAt.value }, { it.id }))
            .groupBy({ pendingUpload -> pendingUpload.destination }, { pendingUpload -> pendingUpload.id })
            .forEach { (destination, destinationIds) ->
                val folder = destination?.let { folderId -> getExistingFolder(folderId) }
                if (folder == null) {
                    withoutDestination += destinationIds
                } else {
                    uploadPendingFiles(folder, destinationIds, notifications)
                        .onSuccess { started += destinationIds }
                        .onFailure { failure -> error = error ?: failure }
                }
            }
        UploadAgainResult(started = started, withoutDestination = withoutDestination, error = error)
    }

    suspend operator fun invoke(
        folderId: FolderId,
        ids: Set<String>,
        notifications: Notifications = Notifications.TurnedOn,
    ): Result<Unit> = coRunCatchingException {
        val completeIds = repository.getPendingUploads(folderId.userId, ids)
            .filter { pendingUpload -> pendingUpload.isComplete }
            .map { pendingUpload -> pendingUpload.id }
        if (completeIds.isEmpty()) return@coRunCatchingException
        val folder = getDecryptedDriveLink(folderId.userId, folderId).toResult().getOrThrow()
        uploadPendingFiles(folder, completeIds, notifications).getOrThrow()
    }

    private suspend fun getExistingFolder(folderId: FolderId): DriveLink.Folder? =
        getDecryptedDriveLink(folderId.userId, folderId).toResult().getOrNull()
            ?.takeUnless { folder -> isLinkOrAnyAncestorTrashed(folder.userId, folder.nodeUid) }
}
