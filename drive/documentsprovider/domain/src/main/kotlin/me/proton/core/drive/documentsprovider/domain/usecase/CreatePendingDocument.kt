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

package me.proton.core.drive.documentsprovider.domain.usecase

import android.provider.DocumentsContract
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.documentsprovider.domain.entity.DocumentId
import me.proton.core.drive.drivelink.domain.usecase.GetMimeType
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.usecase.CreatePendingFile
import me.proton.core.drive.share.domain.usecase.GetMainShare
import me.proton.core.drive.upload.domain.resolver.UriResolver
import me.proton.core.drive.upload.domain.usecase.GetUploadFileName
import java.io.FileNotFoundException
import javax.inject.Inject

class CreatePendingDocument @Inject constructor(
    private val isDocumentsProviderUploadEnabled: IsDocumentsProviderUploadEnabled,
    private val withDriveLinkFolder: WithDriveLinkFolder,
    private val getMainShare: GetMainShare,
    private val getUploadFileName: GetUploadFileName,
    private val getMimeType: GetMimeType,
    private val createPendingFile: CreatePendingFile,
) {

    suspend operator fun invoke(
        parentDocumentId: DocumentId,
        mimeType: String?,
        displayName: String?,
    ): DocumentId {
        val userId = parentDocumentId.userId
        if (!isDocumentsProviderUploadEnabled(userId)) {
            throw UnsupportedOperationException("Creating documents is not supported")
        }
        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
            throw UnsupportedOperationException("Creating folders is not supported")
        }
        require(!displayName.isNullOrBlank()) { "Document name is missing" }
        require(parentDocumentId.uploadId == null && parentDocumentId.pendingUploadId == null) {
            "Parent document must be a folder"
        }
        return withDriveLinkFolder(parentDocumentId) { _, folder ->
            val mainShare = getMainShare(userId).toResult().getOrThrow()
            require(folder.id.shareId == mainShare.id) { "Parent folder must be in My files" }
            val name = getUploadFileName(UriResolver.UriInfo(displayName, null, null, null))
            val pendingUpload = createPendingFile(
                userId = userId,
                name = name,
                mimeType = mimeType?.takeIf { type -> type.isNotBlank() } ?: getMimeType(name),
                origin = PendingUpload.Origin.OTHER_APP,
                destination = folder.id,
            ).getOrElse { error ->
                throw FileNotFoundException("Cannot create the document").apply { initCause(error) }
            }
            DocumentId(userId, pendingUploadId = pendingUpload.id)
        }
    }
}
