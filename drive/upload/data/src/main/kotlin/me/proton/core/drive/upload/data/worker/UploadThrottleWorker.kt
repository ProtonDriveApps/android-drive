/*
 * Copyright (c) 2022-2024 Proton AG.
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
package me.proton.core.drive.upload.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.data.entity.LoggerLevel.WARNING
import me.proton.core.drive.base.data.extension.isRetryable
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.data.workmanager.addTags
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.LogTag.UPLOAD
import me.proton.core.drive.base.domain.util.coRunCatching
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linkupload.domain.entity.NetworkTypeProviderType
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.extension.parentLinkId
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLink
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLinksWithUriByPriority
import me.proton.core.drive.linkupload.domain.usecase.UpdateUploadState
import me.proton.core.drive.upload.data.extension.logTag
import me.proton.core.drive.upload.data.extension.uniqueUploadWorkName
import me.proton.core.drive.upload.data.provider.NetworkTypeProvider
import me.proton.core.drive.upload.domain.usecase.GetNextUploadFileLinks
import me.proton.core.drive.upload.domain.usecase.RemoveUploadFile
import me.proton.core.util.kotlin.CoreLogger

@HiltWorker
class UploadThrottleWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val workManager: WorkManager,
    private val updateUploadState: UpdateUploadState,
    private val getNextUploadFileLinks: GetNextUploadFileLinks,
    private val networkTypeProviders: @JvmSuppressWildcards Map<NetworkTypeProviderType, NetworkTypeProvider>,
    private val cleanupWorkers: CleanupWorkers,
    private val getUploadFileLinksWithUriByPriority: GetUploadFileLinksWithUriByPriority,
    private val removeUploadFile: RemoveUploadFile,
    private val getUploadFileLink: GetUploadFileLink,
) : CoroutineWorker(appContext, workerParams) {
    private val userId =
        UserId(requireNotNull(inputData.getString(WorkerKeys.KEY_USER_ID)) { "User id is required" })

    override suspend fun doWork(): Result = coRunCatching {
        cleanupOrphanedUploadFileLinks()
        getNextUploadFileLinks(userId).getOrThrow().also { uploadFileLinks ->
            CoreLogger.d(
                UPLOAD,
                "UploadThrottleWorker($runAttemptCount) upload ${uploadFileLinks.size} files"
            )
        }.forEach { uploadFileLink ->
            if (uploadFileLink.isNotEnqueued()) {
                coRunCatchingException { uploadFileLink.enqueueWithSdk() }.onFailure { error ->
                    // Cancelling an upload removes it while this batch is being queued; its
                    // cleanup step then fails to find it. Skip it and queue the others.
                    if (!uploadFileLink.wasRemoved()) throw error
                    CoreLogger.d(
                        tag = uploadFileLink.logTag(),
                        message = "UploadThrottleWorker($runAttemptCount) skips upload removed while queueing",
                    )
                    return@forEach
                }
                updateUploadState(uploadFileLink.id, UploadState.IDLE)
                CoreLogger.d(
                    tag = uploadFileLink.logTag(),
                    message = """
                        UploadThrottleWorker($runAttemptCount) enqueue upload ${uploadFileLink.id} 
                        size ${uploadFileLink.size}
                        priority ${uploadFileLink.priority}
                    """.trimIndent().replace("\n", " "),
                )
            } else {
                CoreLogger.w(
                    tag = uploadFileLink.logTag(),
                    message = """
                        UploadThrottleWorker($runAttemptCount) was already enqueued upload ${uploadFileLink.id} 
                        size ${uploadFileLink.size}
                        priority ${uploadFileLink.priority}
                    """.trimIndent().replace("\n", " "),
                )
            }
        }
    }.fold(
        onSuccess = { Result.success() },
        onFailure = { error ->
            when {
                error is CancellationException -> throw error
                error.isRetryable -> {
                    error.log(UPLOAD, "Cannot enqueue files to be uploaded, will retry", WARNING)
                    Result.retry()
                }

                else -> {
                    error.log(UPLOAD, "Cannot enqueue files to be uploaded")
                    Result.failure()
                }
            }
        }
    )

    private suspend fun UploadFileLink.enqueueWithSdk() {
        requireNotNull(networkTypeProviders[networkTypeProviderType])
            .get(parentLinkId)
            .let { networkType ->
                FileUploadFlow.Sdk(
                    workManager = workManager,
                    userId = this@UploadThrottleWorker.userId,
                    uploadFileLinkId = id,
                    networkType = networkType,
                    cleanupWorkers = cleanupWorkers,
                ).enqueueWork(
                    uploadTags = listOf("sdk", id.uniqueUploadWorkName),
                    uriString = requireNotNull(uriString),
                ).await()
            }
    }

    // GetUploadFileLink reports a missing link as NoSuchElementException, which toResult wraps.
    private suspend fun UploadFileLink.wasRemoved(): Boolean =
        generateSequence(getUploadFileLink(id).toResult().exceptionOrNull()) { error -> error.cause }
            .any { error -> error is NoSuchElementException }

    private suspend fun cleanupOrphanedUploadFileLinks() = coRunCatching {
        getUploadFileLinksWithUriByPriority(
            userId = userId,
            states = UploadState.entries.toSet() - UploadState.UNPROCESSED,
            count = Int.MAX_VALUE,
        ).firstOrNull()
            ?.filter { uploadFileLink -> uploadFileLink.isNotEnqueued() }
            ?.forEach { uploadFileLink -> uploadFileLink.cleanupOrphaned() }
    }.onFailure { error ->
        error.log(UPLOAD, "Cannot clean up orphaned upload file links", WARNING)
    }

    private suspend fun UploadFileLink.cleanupOrphaned() {
        CoreLogger.w(logTag(), "Orphaned upload file link in state $state, cleaning up")
        if (state == UploadState.CLEANUP) {
            removeUploadFile(this).getOrNull(
                tag = logTag(),
                message = "Cannot remove orphaned upload file link",
            )
        } else {
            workManager.enqueue(
                UploadCleanupWorker.getWorkRequest(
                    userId = userId,
                    uploadFileLinkId = id,
                    reason = Event.Upload.Reason.ERROR_OTHER,
                    tags = listOf(id.uniqueUploadWorkName),
                )
            ).await()
        }
    }

    private suspend fun UploadFileLink.isNotEnqueued(): Boolean {
        val workInfos = workManager
            .getWorkInfosByTagFlow(id.uniqueUploadWorkName).first()
        return workInfos.none { workInfo -> !workInfo.state.isFinished }
    }

    companion object {
        fun getWorkRequest(
            userId: UserId,
            tags: List<String> = emptyList(),
        ): OneTimeWorkRequest =
            OneTimeWorkRequest.Builder(UploadThrottleWorker::class.java)
                .setInputData(
                    Data.Builder()
                        .putString(WorkerKeys.KEY_USER_ID, userId.id)
                        .build()
                )
                .addTags(listOf(userId.id) + tags)
                .build()
    }
}
