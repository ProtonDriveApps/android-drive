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

package me.proton.core.drive.pending.upload.data.handler

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.usecase.AnnouncePendingUploadNotUploaded
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingFileFromUri
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import javax.inject.Inject

class PendingUploadNotUploadedSourceHandler @Inject constructor(
    private val getPendingFileFromUri: GetPendingFileFromUri,
    private val repository: PendingUploadRepository,
    private val announcePendingUploadNotUploaded: AnnouncePendingUploadNotUploaded,
) : UploadSourceHandler {

    override suspend fun onUploadFinished(
        userId: UserId,
        uriString: String,
        result: UploadSourceResult,
    ) {
        val (outcome, reason) = when (result) {
            is UploadSourceResult.Succeeded -> return
            is UploadSourceResult.Failed -> PendingUpload.Outcome.FAILED to result.reason
            is UploadSourceResult.Cancelled -> PendingUpload.Outcome.CANCELLED to null
        }
        val pendingFile = getPendingFileFromUri(userId, uriString) ?: return
        repository.setOutcome(userId, listOf(pendingFile.id), outcome, reason)
        announcePendingUploadNotUploaded(userId, uriString, outcome).getOrThrow()
    }
}
