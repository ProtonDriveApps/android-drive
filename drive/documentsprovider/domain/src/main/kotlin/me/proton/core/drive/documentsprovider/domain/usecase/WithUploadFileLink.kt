/*
 * Copyright (c) 2022-2023 Proton AG.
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

package me.proton.core.drive.documentsprovider.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.documentsprovider.domain.entity.DocumentId
import me.proton.core.drive.drivelink.domain.extension.nodeUid
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLink
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WithUploadFileLink @Inject constructor(
    val withDriveLinkFile: WithDriveLinkFile,
    val getUploadFileLink: GetUploadFileLink,
) {

    suspend inline operator fun <T> invoke(
        documentId: DocumentId,
        crossinline block: suspend (UserId, UploadFileLink) -> T,
    ): T? = coRunCatchingException {
        CoreLogger.d(LogTag.DOCUMENTS_PROVIDER, "Trying to retrieve UploadFileLink: $documentId")
        documentId.uploadId?.let { uploadId ->
            block(documentId.userId, getUploadFileLink(uploadId.toLong()).toResult().getOrThrow())
        } ?: withDriveLinkFile(documentId) { userId, driveLink ->
            block(userId, getUploadFileLink(userId, driveLink.nodeUid).toResult().getOrThrow())
        }
    }.getOrNull()
}
