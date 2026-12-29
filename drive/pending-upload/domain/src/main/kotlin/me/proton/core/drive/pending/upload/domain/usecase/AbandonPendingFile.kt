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
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class AbandonPendingFile @Inject constructor(
    private val repository: PendingUploadRepository,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val pendingFileSystem: PendingFileSystem,
) {

    suspend operator fun invoke(
        userId: UserId,
        id: String,
        coroutineContext: CoroutineContext = Dispatchers.IO,
    ): Result<Unit> = coRunCatchingException(coroutineContext) {
        val pendingUpload = repository.getPendingUpload(userId, id)
            ?: throw NoSuchElementException("Pending upload not found")
        check(!pendingUpload.isComplete) { "Pending file is complete" }
        discard(pendingUpload)
    }

    internal suspend fun discardAfter(failure: Throwable, pendingUpload: PendingUpload): Nothing {
        runCatching { discard(pendingUpload) }.onFailure { error -> failure.addSuppressed(error) }
        throw failure
    }

    private suspend fun discard(pendingUpload: PendingUpload) = withContext(NonCancellable) {
        val folder = getPendingFileFolder(pendingUpload.userId, pendingUpload.id)
        check(!File(folder, PendingFileName.encode(pendingUpload.name)).exists()) { "Pending file is committed" }
        if (!pendingFileSystem.deleteRecursively(folder)) throw IOException("Cannot delete the pending file folder")
        repository.delete(pendingUpload.userId, listOf(pendingUpload.id))
    }
}
