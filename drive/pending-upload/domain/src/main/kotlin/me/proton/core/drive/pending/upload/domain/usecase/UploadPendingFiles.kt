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
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.upload.domain.entity.Notifications
import me.proton.core.drive.drivelink.upload.domain.usecase.UploadFiles
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linkupload.domain.entity.UploadFileDescription
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadFileProperties
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.usecase.GetUploadBulkUriStrings
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLinks
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.exception.MissingPendingUploadsException
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.upload.domain.exception.NotEnoughSpaceException
import javax.inject.Inject

class UploadPendingFiles @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingFile: GetPendingFile,
    private val getPendingFileUri: GetPendingFileUri,
    private val uploadFiles: UploadFiles,
    private val getUploadFileLinks: GetUploadFileLinks,
    private val getUploadBulkUriStrings: GetUploadBulkUriStrings,
    private val announcePendingUploadsResolved: AnnouncePendingUploadsResolved,
    private val announcePendingUploadNotUploaded: AnnouncePendingUploadNotUploaded,
) {

    suspend operator fun invoke(
        folder: DriveLink.Folder,
        ids: List<String>,
        notifications: Notifications = Notifications.TurnedOn,
        background: Boolean = false,
        priority: Long = UploadFileLink.USER_PRIORITY,
    ): Result<Unit> = coRunCatchingException {
        val userId = folder.userId
        val distinctIds = ids.distinct()
        val pendingUploads = repository.getPendingUploads(userId, distinctIds).associateBy { it.id }
        val missingIds = distinctIds.filterNot { id -> pendingUploads[id]?.isComplete == true }
        if (missingIds.isNotEmpty()) throw MissingPendingUploadsException(missingIds.toSet())
        val ready = distinctIds.map { id -> pendingUploads.getValue(id) }
        val liveUriStrings = getLiveUriStrings(userId)
        val notLive = ready
            .map { pendingUpload -> pendingUpload to getPendingFileUri(pendingUpload) }
            .filterNot { (_, uriString) -> uriString in liveUriStrings }
        if (notLive.isEmpty()) return@coRunCatchingException
        val notLiveIds = notLive.map { (pendingUpload, _) -> pendingUpload.id }
        repository.startUpload(userId, notLiveIds, folder.id)
        val descriptions = notLive.map { (pendingUpload, uriString) ->
            pendingUpload.toUploadFileDescription(uriString)
        }
        uploadFiles(
            folder = folder,
            uploadFileDescriptions = descriptions,
            notifications = notifications,
            shouldDeleteSource = false,
            background = background,
            priority = priority,
        ).onSuccess {
            withContext(NonCancellable) { announceResolved(userId, notLive) }
        }.onFailure { error ->
            repository.setOutcome(
                userId = userId,
                ids = notLiveIds,
                outcome = PendingUpload.Outcome.FAILED,
                reason = if (error is NotEnoughSpaceException) {
                    Event.Upload.Reason.ERROR_DRIVE_STORAGE
                } else {
                    Event.Upload.Reason.ERROR_OTHER
                },
            )
        }.getOrThrow()
    }

    private suspend fun announceResolved(userId: UserId, started: List<Pair<PendingUpload, String>>) {
        val startedIds = started.map { (pendingUpload, _) -> pendingUpload.id }
        val endedAgain = getOutcomes(userId, startedIds).getOrDefault(emptyMap())
        val resolvedIds = startedIds.filterNot { id -> id in endedAgain }
        announcePendingUploadsResolved(userId, resolvedIds)
        val endedMeanwhile = getOutcomes(userId, resolvedIds).getOrDefault(emptyMap())
        started.forEach { (pendingUpload, uriString) ->
            endedMeanwhile[pendingUpload.id]?.let { outcome ->
                announcePendingUploadNotUploaded(userId, uriString, outcome)
            }
        }
    }

    private suspend fun getOutcomes(
        userId: UserId,
        ids: List<String>,
    ): Result<Map<String, PendingUpload.Outcome>> = coRunCatchingException {
        repository.getPendingUploads(userId, ids)
            .mapNotNull { pendingUpload -> pendingUpload.lastOutcome?.let { outcome -> pendingUpload.id to outcome } }
            .toMap()
    }

    private suspend fun getLiveUriStrings(userId: UserId): Set<String> {
        val bulkUriStrings = getUploadBulkUriStrings(userId).first()
        return getUploadFileLinks(userId).first()
            .filter { uploadFileLink -> uploadFileLink.state != UploadState.CLEANUP }
            .mapNotNull { uploadFileLink -> uploadFileLink.uriString }
            .toSet() + bulkUriStrings
    }

    private suspend fun PendingUpload.toUploadFileDescription(uriString: String): UploadFileDescription {
        val lastModified = withContext(Dispatchers.IO) { getPendingFile(this@toUploadFileDescription).lastModified() }
        return UploadFileDescription(
            uri = uriString,
            properties = UploadFileProperties(
                name = name,
                mimeType = mimeType,
                size = size,
                lastModified = lastModified.takeIf { it > 0 }?.let(::TimestampMs) ?: createdAt,
            ),
        )
    }
}
