/*
 * Copyright (c) 2021-2023 Proton AG.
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
package me.proton.core.drive.drivelink.download.domain.usecase

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import me.proton.core.domain.arch.DataResult
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.usecase.GetCacheFolder
import me.proton.core.drive.base.domain.usecase.GetPermanentFolder
import me.proton.core.drive.base.domain.usecase.isConnectedToNetwork
import me.proton.core.drive.base.domain.util.coRunCatching
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetDecryptedDriveLink
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.file.base.domain.extension.toXAttr
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.decryptedFileName
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.linkdownload.domain.entity.DownloadState
import me.proton.core.drive.linkdownload.domain.usecase.GetDownloadState
import me.proton.core.drive.linkdownload.domain.usecase.HasSignatureVerificationFailed
import me.proton.core.drive.linkdownload.domain.usecase.RemoveDownloadState
import me.proton.core.drive.linkoffline.domain.usecase.IsLinkOrAnyAncestorMarkedAsOffline
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import javax.inject.Inject

class GetFile @Inject constructor(
    private val download: Download,
    private val cancelDownload: CancelDownload,
    private val getDownloadProgress: GetDownloadProgress,
    private val getDownloadState: GetDownloadState,
    private val getCacheFolder: GetCacheFolder,
    private val getPermanentFolder: GetPermanentFolder,
    private val getDecryptedDriveLink: GetDecryptedDriveLink,
    private val isConnectedToNetwork: isConnectedToNetwork,
    private val removeDownloadState: RemoveDownloadState,
    private val isLinkOrAnyAncestorMarkedAsOffline: IsLinkOrAnyAncestorMarkedAsOffline,
    private val hasSignatureVerificationFailed: HasSignatureVerificationFailed,
) {
    operator fun invoke(
        revisionContext: RevisionContext,
        checkSignature: Boolean = true,
        retryable: Boolean = false,
    ): Flow<State> = flow {
        val logId = revisionContext.nodeUid.linkId.logId()
        CoreLogger.d(LogTag.GET_FILE, "Getting file $logId")

        // The name must match what DownloadFile and MoveFileIfExists write the file as.
        val fileName = revisionContext.revisionUid.decryptedFileName
        val claimedSize = revisionContext.clearTextSize()

        val cacheFile = File(
            getCacheFolder(revisionContext.userId, revisionContext.revisionUid),
            fileName,
        )
        if (cacheFile.isComplete(claimedSize, logId)) {
            CoreLogger.d(LogTag.GET_FILE, "Cache file for $logId already exists!")
            return@flow checkFileSignature(revisionContext, cacheFile, checkSignature)
        }

        val permanentFile = File(
            getPermanentFolder(revisionContext.userId, revisionContext.revisionUid),
            fileName,
        )
        if (permanentFile.isComplete(claimedSize, logId, deleteOnSizeMismatch = false)) {
            CoreLogger.d(LogTag.GET_FILE, "Permanent file for $logId already exists!")
            return@flow checkFileSignature(revisionContext, permanentFile, checkSignature)
        }

        CoreLogger.d(LogTag.GET_FILE, "File for $logId doesn't exists")
        removeDownloadState(revisionContext)
        CoreLogger.d(LogTag.GET_FILE, "File $logId is not downloaded yet, let's download it!")
        if (!retryable && !isConnectedToNetwork()) {
            CoreLogger.w(
                LogTag.GET_FILE,
                "Download $logId failed as it is not retryable and there is no network connection",
            )
            return@flow emit(State.Error.NoConnection)
        }
        download(revisionContext, retryable).getOrThrow()
        try {
            waitForDownloadToFinish(revisionContext)
        } catch (e: Exception) {
            if (e is CancellationException) {
                throw e
            }
            CoreLogger.w(LogTag.GET_FILE, e, "There was an error while downloading $logId")
            return@flow emit(State.Error.Downloading(e))
        }
        CoreLogger.i(LogTag.GET_FILE, "File $logId is downloaded!")
        val parentFolder = if (revisionContext.isMarkedAsOffline()) {
            getPermanentFolder(revisionContext.userId, revisionContext.revisionUid)
        } else {
            getCacheFolder(revisionContext.userId, revisionContext.revisionUid)
        }
        checkFileSignature(revisionContext, File(parentFolder, fileName), checkSignature)
    }.flowOn(Dispatchers.IO)

    // TODO: read this from FileNode.activeRevision.claimedSize once ProtonSdkClient.getNode is
    //  served locally. It can hit the network, and this runs before every cache hit check.
    private suspend fun RevisionContext.clearTextSize(): Long? =
        getDecryptedDriveLink(userId, nodeUid, failOnDecryptionError = false)
            .toResult()
            .getOrNull(LogTag.GET_FILE, "Cannot get drive link for ${nodeUid.linkId.logId()}")
            ?.let { driveLink -> driveLink as? DriveLink.File }
            ?.cryptoXAttr
            ?.value
            ?.toXAttr()
            ?.getOrNull(LogTag.GET_FILE, "Cannot parse xAttr for ${nodeUid.linkId.logId()}")
            ?.common
            ?.size

    private suspend fun RevisionContext.isMarkedAsOffline(): Boolean =
        isLinkOrAnyAncestorMarkedAsOffline(userId, nodeUid)

    private suspend fun FlowCollector<State>.checkFileSignature(
        revisionContext: RevisionContext,
        file: File,
        checkSignature: Boolean,
    ) {
        val failed = checkSignature && hasSignatureVerificationFailed(
            revisionContext.userId,
            revisionContext.nodeUid,
        ).getOrDefault(false)
        if (failed) {
            emit(State.Error.VerifyingSignature(RuntimeException("Throwable is not available")))
        } else {
            emit(State.Ready(Uri.fromFile(file)))
        }
    }

    private suspend fun FlowCollector<State>.waitForDownloadToFinish(
        revisionContext: RevisionContext,
    ) {
        try {
            waitForReadyState(revisionContext)
        } catch (e: CancellationException) {
            if (!revisionContext.isMarkedAsOffline()) {
                CoreLogger.d(
                    LogTag.GET_FILE,
                    "Downloading ${revisionContext.nodeUid.linkId.logId()} will be cancelled due to CancellationException",
                )
                withContext(NonCancellable) {
                    cancelDownload(revisionContext)
                }
            }
            throw e
        }
    }

    private suspend fun FlowCollector<State>.waitForReadyState(
        revisionContext: RevisionContext,
    ): DownloadState.Ready {
        val logId = revisionContext.nodeUid.linkId.logId()
        CoreLogger.d(LogTag.GET_FILE, "Waiting for file $logId to be downloaded!")
        var emittedDownloadingOnce = false
        var previousState: DownloadState? = DownloadState.Error
        while (true) {
            val state = getDownloadState(revisionContext).first { result ->
                when (result) {
                    is DataResult.Processing -> false
                    is DataResult.Success,
                    is DataResult.Error -> true
                }
            }.toResult().getOrThrow()
            if (previousState?.javaClass != state?.javaClass) {
                CoreLogger.d(
                    tag = LogTag.GET_FILE,
                    message = "Current download state for file $logId is ${state?.javaClass?.simpleName}",
                )
                previousState = state
            }
            when (state) {
                null -> continue
                DownloadState.Downloading,
                is DownloadState.Downloaded -> {
                    if (!emittedDownloadingOnce) {
                        emittedDownloadingOnce = emitDownloading(revisionContext)
                    }
                    continue
                }
                is DownloadState.Ready -> return state
                DownloadState.Error -> throw IllegalStateException("File is not downloaded")
            }
        }
    }

    private suspend fun FlowCollector<State>.emitDownloading(
        revisionContext: RevisionContext,
    ): Boolean = getDownloadProgress(revisionContext)?.let { progress ->
        emit(State.Downloading(progress))
        true
    } ?: false

    /** Deletes a cache copy on a size mismatch; a kept offline copy stays, the claimed size is unverified. */
    private fun File.isComplete(
        claimedSize: Long?,
        logId: String,
        deleteOnSizeMismatch: Boolean = true,
    ): Boolean {
        if (!exists()) return false
        if (claimedSize == null) {
            CoreLogger.w(LogTag.GET_FILE, "Cannot found real size for $logId")
            return length() != 0L
        }
        val delta = claimedSize - length()
        if (delta != 0L) {
            CoreLogger.w(LogTag.GET_FILE, "Unexpected size of existing file for $logId, delta=$delta")
            if (!deleteOnSizeMismatch) return length() != 0L
            delete()
            return false
        }
        return true
    }

    sealed class State {
        data class Downloading(val progress: Flow<Percentage>) : State()
        object Decrypting : State()
        data class Ready(val uri: Uri) : State()
        sealed class Error : State() {
            object NoConnection : Error()
            object NotFound : Error()
            data class Downloading(val throwable: Throwable) : Error()
            data class VerifyingSignature(val throwable: Throwable) : Error()
            data class Decrypting(val throwable: Throwable) : Error()
        }
    }
}
