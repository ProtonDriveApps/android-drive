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

import me.proton.core.drive.documentsprovider.domain.entity.DocumentId
import me.proton.core.drive.pending.upload.domain.usecase.AbandonPendingFile
import java.io.FileNotFoundException
import javax.inject.Inject

class DeletePendingDocument @Inject constructor(
    private val getPendingDocument: GetPendingDocument,
    private val abandonPendingFile: AbandonPendingFile,
) {
    suspend operator fun invoke(documentId: DocumentId) {
        val pendingUpload = getPendingDocument(documentId)
            ?: throw FileNotFoundException("Pending document not found")
        if (pendingUpload.isComplete) {
            throw UnsupportedOperationException("A written document cannot be deleted")
        }
        abandonPendingFile(pendingUpload.userId, pendingUpload.id).getOrThrow()
    }
}
