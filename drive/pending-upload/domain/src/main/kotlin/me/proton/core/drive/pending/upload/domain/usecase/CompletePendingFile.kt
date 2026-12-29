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
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.extension.moveAtomicallyTo
import me.proton.core.drive.pending.upload.domain.extension.syncFile
import me.proton.core.drive.pending.upload.domain.extension.syncFolder
import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class CompletePendingFile @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val abandonPendingFile: AbandonPendingFile,
    private val pendingFileSystem: PendingFileSystem,
) {

    suspend operator fun invoke(
        userId: UserId,
        id: String,
        allowEmpty: Boolean = false,
        coroutineContext: CoroutineContext = Dispatchers.IO,
    ): Result<PendingUpload> = coRunCatchingException(coroutineContext) {
        val pendingUpload = repository.getPendingUpload(userId, id)
            ?: throw NoSuchElementException("Pending upload not found")
        if (pendingUpload.isComplete) {
            pendingUpload
        } else {
            try {
                commit(pendingUpload, allowEmpty)
            } catch (e: Throwable) {
                if (keepWritten(pendingUpload, allowEmpty, e)) throw e
                abandonPendingFile.discardAfter(e, pendingUpload)
            }
        }
    }

    internal suspend fun commit(pendingUpload: PendingUpload, allowEmpty: Boolean): PendingUpload =
        withContext(NonCancellable) {
            val folder = getPendingFileFolder(pendingUpload.userId, pendingUpload.id)
            val file = File(folder, PendingFileName.encode(pendingUpload.name))
            if (!file.exists()) {
                val incoming = File(folder, PendingFileName.INCOMING)
                if (!incoming.isFile) throw FileNotFoundException("Pending file has no incoming file")
                check(allowEmpty || incoming.length() > 0) { "Pending file is empty" }
                incoming.syncFile(pendingFileSystem)
                incoming.moveAtomicallyTo(file, pendingFileSystem)
                folder.syncFolder(pendingFileSystem)
            }
            val size = file.length().bytes
            repository.complete(pendingUpload.userId, pendingUpload.id, size)
            pendingUpload.copy(size = size, isComplete = true)
        }

    private suspend fun keepWritten(
        pendingUpload: PendingUpload,
        allowEmpty: Boolean,
        failure: Throwable,
    ): Boolean = withContext(NonCancellable) {
        runCatching {
            val folder = getPendingFileFolder(pendingUpload.userId, pendingUpload.id)
            val file = File(folder, PendingFileName.encode(pendingUpload.name))
            val incoming = File(folder, PendingFileName.INCOMING)
            val isWritten = !file.exists() && incoming.isFile && (allowEmpty || incoming.length() > 0)
            if (isWritten) {
                runCatching { incoming.moveAtomicallyTo(file, pendingFileSystem) }
                    .onFailure { error -> failure.addSuppressed(error) }
            }
            isWritten
        }.getOrElse { error ->
            failure.addSuppressed(error)
            false
        }
    }
}
