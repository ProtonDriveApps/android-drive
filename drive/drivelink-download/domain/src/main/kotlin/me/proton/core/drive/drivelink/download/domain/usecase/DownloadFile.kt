/*
 * Copyright (c) 2025 Proton AG.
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

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeout
import me.proton.android.drive.verifier.domain.exception.ContentDigestVerifierException
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.exception.SdkQueueTimeoutException
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.extension.mapWithPrevious
import me.proton.core.drive.base.domain.extension.requireIsInstance
import me.proton.core.drive.base.domain.extension.toHex
import me.proton.core.drive.base.domain.extension.toPercentage
import me.proton.core.drive.base.domain.formatter.DateTimeFormatter
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.LogTag.DOWNLOAD
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.GetDownloadStagingTempFolder
import me.proton.core.drive.base.domain.usecase.IsRetryable
import me.proton.core.drive.base.domain.usecase.ReportError
import me.proton.core.drive.base.domain.util.closeOnFailure
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.crypto.domain.usecase.IntegrityMetricsNotifier
import me.proton.core.drive.drivelink.download.domain.manager.DownloadSdkManager
import me.proton.core.drive.file.base.domain.extension.captureTime
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.decryptedFileName
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.revisionId
import me.proton.core.drive.link.domain.provider.ProtonSdkClientProvider
import me.proton.core.drive.linkdownload.domain.manager.DownloadSpeedManager
import me.proton.core.drive.linkdownload.domain.usecase.RemoveSignatureVerificationFailed
import me.proton.core.drive.linkdownload.domain.usecase.SetSignatureVerificationFailed
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.DownloadAbortedException
import me.proton.drive.sdk.DownloadController
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkError
import me.proton.drive.sdk.ProtonSdkError.ErrorDomain
import me.proton.drive.sdk.entity.FileDownloaderRequest
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.PhotosDownloaderRequest
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject

/** Reports its failures except an [SdkQueueTimeoutException], which callers log. */
class DownloadFile @Inject constructor(
    private val downloadSdkManager: DownloadSdkManager,
    private val moveFileIfExists: MoveFileIfExists,
    private val getDownloadStagingTempFolder: GetDownloadStagingTempFolder,
    private val setSignatureVerificationFailed: SetSignatureVerificationFailed,
    private val removeSignatureVerificationFailed: RemoveSignatureVerificationFailed,
    private val protonSdkClientProvider: ProtonSdkClientProvider,
    private val verifyDownloadedFile: VerifyDownloadedFile,
    private val integrityMetricsNotifier: IntegrityMetricsNotifier,
    private val configurationProvider: ConfigurationProvider,
    private val reportError: ReportError,
    private val dateTimeFormatter: DateTimeFormatter,
    private val downloadSpeedManager: DownloadSpeedManager,
    private val isRetryable: IsRetryable,
) {

    suspend operator fun invoke(
        revisionContext: RevisionContext,
        progress: MutableStateFlow<Percentage>,
    ): Result<Unit> = coroutineScope {
        var file: File?
        var tmpFile: File?
        coRunCatchingException {
            file = moveFileIfExists(revisionContext.userId, revisionContext.revisionUid).getOrThrow()
            if (file.exists()) {
                CoreLogger.d(DOWNLOAD, "File already downloaded")
                return@coRunCatchingException
            }


            tmpFile = File(
                getDownloadStagingTempFolder(userId = revisionContext.userId, revisionUid = revisionContext.revisionUid),
                revisionContext.revisionUid.decryptedFileName,
            )
            when (revisionContext.volumeType) {
                Volume.Type.PHOTO -> {
                    downloadSdkManager.enqueuePhoto(
                        userId = revisionContext.userId,
                        revisionUid = revisionContext.revisionUid,
                    ) { client ->
                        // TODO implement enqueue without timeout and noWaiting = true
                        withSdkQueueTimeout {
                            client.downloader(
                                PhotosDownloaderRequest(
                                    nodeUid = revisionContext.nodeUid,
                                    noWaiting = false,
                                )
                            )
                        }
                    }
                }

                Volume.Type.REGULAR -> {
                    downloadSdkManager.enqueueFile(
                        userId = revisionContext.userId,
                        revisionUid = revisionContext.revisionUid,
                    ) { client ->
                        // TODO implement enqueue without timeout and noWaiting = true
                        withSdkQueueTimeout {
                            client.downloader(
                                FileDownloaderRequest(
                                    revisionUid = revisionContext.revisionUid,
                                    noWaiting = false,
                                )
                            )
                        }
                    }
                }

                else -> error("Cannot download link for volume type: ${revisionContext.volumeType}")
            }

            val controller = downloadSdkManager.controller(revisionContext.revisionUid) { downloader ->
                tmpFile.outputStream().channel.closeOnFailure { channel ->
                    downloader.downloadToStream(
                        coroutineScope = this,
                        channel = channel
                    )
                }
            }
            val job = controller.progressFlow
                .filterNotNull()
                .mapWithPrevious { previous, current ->
                    val bytesDownloaded = current.bytesCompleted - (previous?.bytesCompleted ?: 0L)
                    current.toPercentage() to bytesDownloaded
                }
                .onEach { (percentage, bytesDownloaded) ->
                    progress.value = percentage
                    downloadSpeedManager.add(revisionContext.userId, bytesDownloaded)
                }
                .launchIn(this)
            @Suppress("SwallowedException")
            try {
                controller.tryResume(this)
                downloadSpeedManager.resume()
                removeSignatureVerificationFailed(revisionContext.userId, revisionContext.nodeUid).getOrNull(
                    tag = DOWNLOAD,
                    message = "Failed to remove that signature verification failed"
                )
                controller.awaitCompletion()
            } catch (e: DownloadAbortedException) {
                val cause = e.cause
                if (controller.isNotVerified(e)) {
                    CoreLogger.w(
                        DOWNLOAD,
                        e,
                        "File downloaded but not verified, continuing"
                    )
                    setSignatureVerificationFailed(revisionContext.userId, revisionContext.nodeUid).getOrNull(
                        tag = DOWNLOAD,
                        message = "Failed to set that signature verification failed"
                    )
                } else if (cause != null && isRetryable(cause)) {
                    CoreLogger.d(DOWNLOAD, e, "Download aborted with retryable cause")
                    downloadSdkManager.cancelController(revisionContext.revisionUid)
                    throw cause
                } else {
                    throw e
                }
            } finally {
                job.cancel()
            }

            Files.move(
                tmpFile.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
            if (verifyDownloadedFile.isAllowed(userId = revisionContext.userId)) {
                var node: Node? = null
                var checksumVerified = false
                coRunCatchingException {
                    val nodeUid = revisionContext.nodeUid
                    node = protonSdkClientProvider.getOrCreate(
                        userId = revisionContext.userId,
                        volumeType = revisionContext.volumeType,
                    ).getOrThrow().getNode(nodeUid)
                    checkNotNull(node) { "Cannot get node from: $nodeUid"}
                    val fileNode = requireIsInstance<FileNode>(node) { "Node must be a file from: $nodeUid"}
                    val contentDigests = fileNode.activeRevision.claimedDigests
                    checksumVerified = contentDigests?.sha1Verified == true
                    val sha1 = contentDigests?.sha1?.toHex().orEmpty()
                    verifyDownloadedFile(
                        claimed = sha1,
                        file = file,
                    ).getOrThrow()
                }
                    .onSuccess {
                        integrityMetricsNotifier.downloadVerifier(
                            fileSize = file.length().bytes,
                            isSuccess = true,
                            checksumVerified = checksumVerified,
                        )
                    }
                    .recoverCatching { error ->
                        if (error is ContentDigestVerifierException.Mismatch) {
                            val fileSize = file.length().bytes
                            integrityMetricsNotifier.downloadVerifier(
                                fileSize = fileSize,
                                isSuccess = false,
                                checksumVerified = checksumVerified,
                                throwable = error,
                            )
                            if (checksumVerified) {
                                file.delete()
                                throw error
                            } else {
                                reportError(
                                    tag = LogTag.DOWNLOAD,
                                    error = error,
                                    message = buildString {
                                        append("ContentDigestVerifierException.Mismatch ChecksumVerified=false, ")
                                        append("revisionId=${revisionContext.revisionUid.revisionId}, ")
                                        append("creationTime=${node?.creationTime?.captureTime(dateTimeFormatter)}")
                                    },
                                )
                            }
                        } else {
                            integrityMetricsNotifier.downloadVerifier(
                                fileSize = file.length().bytes,
                                isSuccess = true,
                                checksumVerified = checksumVerified,
                                throwable = error,
                            )
                        }
                    }
                    .getOrThrow()
            }
        }.onFailure { error ->
            // Callers log a queue timeout as a warning, without a Sentry event
            if (error !is SdkQueueTimeoutException) {
                reportError(
                    tag = DOWNLOAD,
                    error = error,
                    message = "Cannot download ${revisionContext.revisionUid.linkId} (sdk)"
                )
            }
        }
    }

    private suspend fun <T> withSdkQueueTimeout(block: suspend () -> T): T = try {
        withTimeout(configurationProvider.sdkQueueTimeout) { block() }
    } catch (exception: TimeoutCancellationException) {
        throw SdkQueueTimeoutException(configurationProvider.sdkQueueTimeout, exception)
    }

    private suspend fun DownloadController.isNotVerified(error: DownloadAbortedException): Boolean {
        val cause = error.cause
        return cause is ProtonDriveSdkException && isNotVerified(cause.error)
    }

    private suspend fun DownloadController.isNotVerified(error: ProtonSdkError?): Boolean {
        return error != null
                && error.domain == ErrorDomain.DataIntegrity
                && isDownloadCompleteWithVerificationIssue()
    }
}
