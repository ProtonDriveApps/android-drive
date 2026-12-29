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

import android.os.Handler
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.documentsprovider.domain.entity.DocumentId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.usecase.AbandonPendingFile
import me.proton.core.drive.pending.upload.domain.usecase.CompletePendingFile
import me.proton.core.drive.pending.upload.domain.usecase.GetPendingFileFolder
import me.proton.core.drive.pending.upload.domain.usecase.UploadPendingFiles
import me.proton.core.drive.pending.upload.domain.util.PendingFileName
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OpenPendingDocument @Inject constructor(
    private val isDocumentsProviderUploadEnabled: IsDocumentsProviderUploadEnabled,
    private val getPendingDocument: GetPendingDocument,
    private val getPendingFileFolder: GetPendingFileFolder,
    private val completePendingFile: CompletePendingFile,
    private val abandonPendingFile: AbandonPendingFile,
    private val withDriveLinkFolder: WithDriveLinkFolder,
    private val uploadPendingFiles: UploadPendingFiles,
) {

    private val opened: MutableSet<Pair<UserId, String>> = ConcurrentHashMap.newKeySet()

    suspend operator fun invoke(
        documentId: DocumentId,
        mode: String?,
        handler: Handler,
    ): ParcelFileDescriptor {
        val modeBits = mode?.let { ParcelFileDescriptor.parseMode(mode) }
        if (modeBits == null || modeBits and ParcelFileDescriptor.MODE_WRITE_ONLY == 0) {
            throw UnsupportedOperationException("$mode is not supported, only writing a new document")
        }
        if (!isDocumentsProviderUploadEnabled(documentId.userId)) {
            throw UnsupportedOperationException("Writing documents is not supported")
        }
        val pendingUpload = getPendingDocument(documentId)
            ?: throw FileNotFoundException("Pending document not found")
        if (pendingUpload.isComplete) {
            throw UnsupportedOperationException("Pending document is already written")
        }
        val key = pendingUpload.userId to pendingUpload.id
        if (!opened.add(key)) {
            throw UnsupportedOperationException("Pending document is already opened")
        }
        return try {
            val incoming = incoming(pendingUpload)
            if (!incoming.isFile) throw FileNotFoundException("Pending document has no incoming file")
            if (incoming.length() > 0) throw UnsupportedOperationException("Pending document is already written")
            ParcelFileDescriptor.open(
                incoming,
                modeBits and ParcelFileDescriptor.MODE_CREATE.inv(),
                handler,
            ) { error -> onClose(pendingUpload, error) }
        } catch (e: Throwable) {
            opened.remove(key)
            throw e
        }
    }

    suspend fun isWritable(pendingUpload: PendingUpload): Boolean = !pendingUpload.isComplete &&
        (pendingUpload.userId to pendingUpload.id) !in opened &&
        incoming(pendingUpload).let { incoming -> incoming.isFile && incoming.length() == 0L }

    private suspend fun incoming(pendingUpload: PendingUpload): File =
        File(getPendingFileFolder(pendingUpload.userId, pendingUpload.id), PendingFileName.INCOMING)

    private fun onClose(pendingUpload: PendingUpload, error: IOException?) = runBlocking {
        when (error) {
            null -> completeAndUpload(pendingUpload)
            is ParcelFileDescriptor.FileDescriptorDetachedException -> CoreLogger.w(
                LogTag.DOCUMENTS_PROVIDER,
                "Pending document ${pendingUpload.id.logId()} was detached and stays unfinished",
            )
            else -> discard(pendingUpload, error)
        }
    }

    private suspend fun completeAndUpload(pendingUpload: PendingUpload) {
        val id = pendingUpload.id.logId()
        val completed = completePendingFile(
            userId = pendingUpload.userId,
            id = pendingUpload.id,
            allowEmpty = true,
        ).getOrElse { error ->
            CoreLogger.w(
                LogTag.DOCUMENTS_PROVIDER,
                "Cannot complete pending document $id: ${error.javaClass.simpleName}",
            )
            return
        }
        val destination = completed.destination ?: return
        coRunCatchingException {
            withDriveLinkFolder(DocumentId(completed.userId, destination)) { _, folder ->
                uploadPendingFiles(folder, listOf(completed.id)).getOrThrow()
            }
        }.onFailure { error ->
            CoreLogger.w(
                LogTag.DOCUMENTS_PROVIDER,
                "Cannot upload pending document $id: ${error.javaClass.simpleName}",
            )
        }
    }

    private suspend fun discard(pendingUpload: PendingUpload, error: IOException) {
        abandonPendingFile(pendingUpload.userId, pendingUpload.id).onFailure { abandonError ->
            CoreLogger.w(
                LogTag.DOCUMENTS_PROVIDER,
                "Cannot discard pending document ${pendingUpload.id.logId()}: ${abandonError.javaClass.simpleName}",
            )
        }
        CoreLogger.e(
            LogTag.DOCUMENTS_PROVIDER,
            "Discarded a document closed with an error: ${error.javaClass.simpleName}",
        )
    }
}
