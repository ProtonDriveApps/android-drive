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
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.extension.copyCancellableTo
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import me.proton.core.drive.upload.domain.resolver.UriResolver
import me.proton.core.drive.upload.domain.usecase.GetUploadFileMimeType
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class AddPendingFileFromUri @Inject constructor(
    private val uriResolver: UriResolver,
    private val getUploadFileMimeType: GetUploadFileMimeType,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val createPendingFile: CreatePendingFile,
    private val completePendingFile: CompletePendingFile,
    private val abandonPendingFile: AbandonPendingFile,
) {

    suspend operator fun invoke(
        userId: UserId,
        uriString: String,
        name: String,
        origin: PendingUpload.Origin,
        destination: FolderId?,
        id: String? = null,
        coroutineContext: CoroutineContext = Dispatchers.IO,
    ): Result<PendingUpload> = coRunCatchingException(coroutineContext) {
        val mimeType = getUploadFileMimeType(uriString)
        val reportedSize = uriResolver.getSize(uriString)?.value?.takeIf { size -> size > 0 }
        val lastModified = uriResolver.getLastModified(uriString)?.value?.takeIf { time -> time > 0 }
        val pendingUpload = createPendingFile.create(userId, name, mimeType, origin, destination, id)
        val committed = try {
            val incoming = File(getPendingFileFolder(userId, pendingUpload.id), PendingFileName.INCOMING)
            val copiedSize = uriResolver.useInputStream(uriString) { inputStream ->
                incoming.outputStream().use { outputStream -> inputStream.copyCancellableTo(outputStream) }
            } ?: throw IOException("Cannot open the source")
            if (reportedSize != null && copiedSize != reportedSize) {
                throw IOException("Copied size differs from the reported size")
            }
            completePendingFile.commit(pendingUpload, allowEmpty = true)
        } catch (e: Throwable) {
            abandonPendingFile.discardAfter(e, pendingUpload)
        }
        lastModified?.let { time ->
            File(getPendingFileFolder(userId, committed.id), PendingFileName.encode(committed.name)).setLastModified(time)
        }
        committed
    }
}
