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

import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.usecase.GetPermanentFolder
import me.proton.core.drive.base.domain.usecase.ReportError
import me.proton.core.drive.documentsprovider.domain.entity.DocumentId
import me.proton.core.drive.drivelink.download.domain.extension.throwable
import me.proton.core.drive.drivelink.download.domain.extension.revisionContext
import me.proton.core.drive.drivelink.download.domain.usecase.GetFile
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.nodeUid
import me.proton.core.drive.linkoffline.domain.usecase.IsLinkOrAnyAncestorMarkedAsOffline
import me.proton.core.domain.entity.UserId
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OpenDocument @Inject constructor(
    private val withDriveLinkFile: WithDriveLinkFile,
    private val getFile: GetFile,
    private val reportError: ReportError,
    private val getPermanentFolder: GetPermanentFolder,
    private val isLinkOrAnyAncestorMarkedAsOffline: IsLinkOrAnyAncestorMarkedAsOffline,
    private val openPendingDocument: OpenPendingDocument,
) {

    private val handlerThread = Handler(HandlerThread("OpenDocumentThread").apply {
        start()
    }.looper)

    private val mutexMap = ConcurrentHashMap<DocumentId, Mutex>()

    suspend operator fun invoke(
        documentId: DocumentId,
        mode: String?,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        if (documentId.pendingUploadId != null) {
            return openPendingDocument(documentId, mode, handlerThread)
        }
        if (mode != "r") {
            throw UnsupportedOperationException("$mode is not supported, only 'r'")
        }
        return openDriveLinkFile(documentId, signal)
    }

    private suspend fun openDriveLinkFile(
        documentId: DocumentId,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor = withDriveLinkFile(documentId) { userId, driveLink ->
        val state = mutexMap.getOrPut(documentId) { Mutex() }.withLock {
            getFile(driveLink.revisionContext, checkSignature = false).first { state ->
                when (state) {
                    is GetFile.State.Ready -> true
                    is GetFile.State.Error -> true
                    else -> signal?.isCanceled == true
                }
            }
        }
        if (state !is GetFile.State.Ready) {
            state.throwable?.let{ error ->
                reportError(
                    tag = LogTag.DOCUMENTS_PROVIDER,
                    error = error,
                    message = "Document could not be opened",
                )
            }
            throw FileNotFoundException("Document could not be opened")
        }

        val file = File(state.uri.path!!)

        if (signal?.isCanceled == true) {
            if (isOfflineCopy(userId, driveLink, file)) {
                CoreLogger.d(
                    LogTag.DOCUMENTS_PROVIDER,
                    "Request for ${driveLink.id.id.logId()} was canceled, keeping its offline copy",
                )
            } else {
                file.delete()
            }
            error("Request was canceled")
        }

        ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_READ_ONLY,
            handlerThread,
        ) { error ->
            if (error != null) {
                CoreLogger.w(
                    LogTag.DOCUMENTS_PROVIDER,
                    error,
                    "An error occurred when file ${documentId.linkId?.id?.logId()} was used by another app"
                )
            }
        }
    }

    private suspend fun isOfflineCopy(userId: UserId, driveLink: DriveLink.File, file: File): Boolean =
        file.isInside(getPermanentFolder(userId)) || isLinkOrAnyAncestorMarkedAsOffline(userId, driveLink.nodeUid)

    private fun File.isInside(folder: File): Boolean = runCatching {
        canonicalFile.toPath().startsWith(folder.canonicalFile.toPath())
    }.getOrDefault(true)
}
