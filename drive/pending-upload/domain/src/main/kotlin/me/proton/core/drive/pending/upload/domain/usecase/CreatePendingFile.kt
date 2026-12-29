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
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.usecase.CreateUuid
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class CreatePendingFile @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val createUuid: CreateUuid,
) {

    suspend operator fun invoke(
        userId: UserId,
        name: String,
        mimeType: String,
        origin: PendingUpload.Origin,
        destination: FolderId?,
        coroutineContext: CoroutineContext = Dispatchers.IO,
    ): Result<PendingUpload> = coRunCatchingException(coroutineContext) {
        create(userId, name, mimeType, origin, destination)
    }

    internal suspend fun create(
        userId: UserId,
        name: String,
        mimeType: String,
        origin: PendingUpload.Origin,
        destination: FolderId?,
        id: String? = null,
    ): PendingUpload {
        require(name.isNotEmpty()) { "Pending file name is empty" }
        val pendingUpload = PendingUpload(
            userId = userId,
            id = id ?: createUuid().toString(),
            name = name,
            mimeType = mimeType,
            size = 0.bytes,
            origin = origin,
            destination = destination,
            createdAt = TimestampMs(),
            isComplete = false,
            lastOutcome = null,
            lastReason = null,
        )
        val folder = getPendingFileFolder(userId, pendingUpload.id)
        if (folder.exists()) throw IOException("Pending file folder already exists")
        try {
            repository.insert(pendingUpload)
            if (!folder.mkdirs()) throw IOException("Cannot create the pending file folder")
            if (!File(folder, PendingFileName.INCOMING).createNewFile()) {
                throw IOException("Cannot create the incoming pending file")
            }
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                runCatching {
                    folder.deleteRecursively()
                    repository.delete(userId, listOf(pendingUpload.id))
                }.onFailure { error -> e.addSuppressed(error) }
            }
            throw e
        }
        return pendingUpload
    }
}
