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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.usecase.GetUploadBulkUriStrings
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLinks
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadState
import me.proton.core.drive.pending.upload.domain.entity.PendingUploadWithState
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.upload.domain.usecase.GetUploadProgress
import javax.inject.Inject

class GetPendingUploads @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingFileUri: GetPendingFileUri,
    private val getUploadFileLinks: GetUploadFileLinks,
    private val getUploadBulkUriStrings: GetUploadBulkUriStrings,
    private val getUploadProgress: GetUploadProgress,
) {

    operator fun invoke(userId: UserId): Flow<List<PendingUploadWithState>> = combine(
        repository.getCompletePendingUploads(userId).map { pendingUploads ->
            pendingUploads.map { pendingUpload -> pendingUpload to getPendingFileUri(pendingUpload) }
        },
        getUploadFileLinks(userId),
        getUploadBulkUriStrings(userId),
    ) { pendingUploads, uploadFileLinks, bulkUriStrings ->
        val liveUploads = uploadFileLinks
            .filter { uploadFileLink -> uploadFileLink.state != UploadState.CLEANUP }
            .groupBy { uploadFileLink -> uploadFileLink.uriString }
        val bulkUris = bulkUriStrings.toSet()
        pendingUploads.map { (pendingUpload, uriString) ->
            PendingUploadWithState(
                pendingUpload = pendingUpload,
                state = liveUploads[uriString]?.liveState()
                    ?: PendingUploadState.Waiting.takeIf { uriString in bulkUris }
                    ?: pendingUpload.lastState(),
            )
        }
    }

    private fun List<UploadFileLink>.liveState(): PendingUploadState =
        firstOrNull { uploadFileLink -> uploadFileLink.state == UploadState.UPLOADING_BLOCKS }
            ?.let { uploadFileLink -> PendingUploadState.Uploading(getUploadProgress(uploadFileLink)) }
            ?: PendingUploadState.Waiting

    private fun PendingUpload.lastState(): PendingUploadState? = when (lastOutcome) {
        PendingUpload.Outcome.FAILED -> PendingUploadState.Failed(lastReason)
        PendingUpload.Outcome.CANCELLED -> PendingUploadState.Cancelled
        null -> null
    }
}
