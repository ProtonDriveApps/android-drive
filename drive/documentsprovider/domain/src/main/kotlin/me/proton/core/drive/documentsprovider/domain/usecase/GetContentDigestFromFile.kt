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

import kotlinx.coroutines.flow.first
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.documentsprovider.domain.entity.DocumentId
import me.proton.core.drive.drivelink.download.domain.extension.throwable
import me.proton.core.drive.drivelink.download.domain.usecase.GetFile
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.userId
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import javax.inject.Inject
import me.proton.core.drive.base.domain.usecase.GetContentDigest as GetBaseContentDigest

class GetContentDigestFromFile @Inject constructor(
    private val openDocument: OpenDocument,
    private val getFile: GetFile,
    private val getBaseContentDigest: GetBaseContentDigest,
) {
    suspend operator fun invoke(fileId: FileId): Result<String> = coRunCatchingException {
        val pfd = openDocument(
            documentId = DocumentId(fileId.userId, fileId),
            mode = "r",
            signal = null,
        )
        FileInputStream(pfd.fileDescriptor).use { inputStream ->
            getBaseContentDigest(inputStream).getOrThrow()
        }
    }

    suspend operator fun invoke(revisionContext: RevisionContext): Result<String> = coRunCatchingException {
        val state = getFile(revisionContext, checkSignature = false).first { state ->
            state is GetFile.State.Ready || state is GetFile.State.Error
        }
        if (state !is GetFile.State.Ready) {
            throw state.throwable ?: FileNotFoundException("File could not be read")
        }
        File(requireNotNull(state.uri.path) { "File has no path" }).inputStream().use { inputStream ->
            getBaseContentDigest(inputStream).getOrThrow()
        }
    }
}
