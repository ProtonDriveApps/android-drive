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

package me.proton.core.drive.upload.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag.UPLOAD_BULK
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.linkupload.domain.entity.UploadBulk
import me.proton.core.drive.linkupload.domain.repository.LinkUploadRepository
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject

class CancelUploadBulks @Inject constructor(
    private val linkUploadRepository: LinkUploadRepository,
    private val reportUploadFinished: ReportUploadFinished,
    private val releaseUploadUri: ReleaseUploadUri,
) {
    suspend operator fun invoke(userId: UserId): Result<Unit> = coRunCatchingException {
        cancelled(userId, linkUploadRepository.removeUploadBulks(userId))
    }

    suspend operator fun invoke(userId: UserId, folderId: FolderId): Result<Unit> = coRunCatchingException {
        cancelled(userId, linkUploadRepository.removeUploadBulks(userId, folderId))
    }

    private suspend fun cancelled(userId: UserId, uploadBulks: List<UploadBulk>) {
        uploadBulks.forEach { uploadBulk ->
            CoreLogger.i(UPLOAD_BULK, "Upload bulk ${uploadBulk.id} was cancelled")
            uploadBulk.uploadFileDescriptions.forEach { description ->
                reportUploadFinished(userId, description.uri, UploadSourceResult.Cancelled())
                    .onFailure { error ->
                        CoreLogger.w(UPLOAD_BULK, error, "Upload source handler failed")
                    }
            }
        }
        uploadBulks
            .flatMap { uploadBulk -> uploadBulk.uploadFileDescriptions }
            .mapNotNull { description -> description.permissionUriString }
            .distinct()
            .forEach { permissionUri ->
                releaseUploadUri(permissionUri).getOrNull(UPLOAD_BULK, "Cannot release uri")
            }
    }
}
