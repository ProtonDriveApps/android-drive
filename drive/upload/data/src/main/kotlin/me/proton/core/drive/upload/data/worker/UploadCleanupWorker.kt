/*
 * Copyright (c) 2021-2024 Proton AG.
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
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import androidx.work.await
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.data.workmanager.addTags
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLink
import me.proton.core.drive.linkupload.domain.usecase.UpdateUploadState
import me.proton.core.drive.upload.data.extension.logTag
import me.proton.core.drive.upload.data.manager.uniqueUploadThrottleWorkName
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_IS_CANCELLED
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_REASON
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_UPLOAD_FILE_LINK_ID
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_USER_ID
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.manager.UploadErrorManager
import me.proton.core.drive.upload.domain.manager.UploadSdkManager
import me.proton.core.drive.upload.domain.usecase.ReleaseUploadUri
import me.proton.core.drive.upload.domain.usecase.AnnounceUploadEvent
import me.proton.core.drive.upload.domain.usecase.RemoveUploadFile
import me.proton.core.drive.upload.domain.usecase.ReportUploadFinished
import me.proton.core.drive.worker.domain.usecase.WorkerRuns
import me.proton.core.util.kotlin.CoreLogger
import me.proton.core.util.kotlin.deserializeOrNull
import me.proton.core.util.kotlin.serialize
import java.util.concurrent.TimeUnit

@HiltWorker
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList")
class UploadCleanupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    workManager: WorkManager,
    broadcastMessages: BroadcastMessages,
    getUploadFileLink: GetUploadFileLink,
    uploadErrorManager: UploadErrorManager,
    private val updateUploadState: UpdateUploadState,
    private val removeUploadFile: RemoveUploadFile,
    private val releaseUploadUri: ReleaseUploadUri,
    private val announceUploadEvent: AnnounceUploadEvent,
    private val uploadSdkManager: UploadSdkManager,
    private val reportUploadFinished: ReportUploadFinished,
    private val itemLifecycle: ItemLifecycle,
    configurationProvider: ConfigurationProvider,
    workerRuns: WorkerRuns,
) : UploadCoroutineWorker(
    appContext = appContext,
    workerParams = workerParams,
    workManager = workManager,
    broadcastMessages = broadcastMessages,
    getUploadFileLink = getUploadFileLink,
    uploadErrorManager = uploadErrorManager,
    configurationProvider = configurationProvider,
    workerRuns = workerRuns,
) {
    private val isCancelled = inputData.getBoolean(KEY_IS_CANCELLED, false)
    private val reason: Event.Upload.Reason = inputData.getString(KEY_REASON)
        ?.deserializeOrNull() ?: Event.Upload.Reason.ERROR_OTHER

    override suspend fun onRetriesExhausted() = Unit

    override suspend fun doLimitedRetryUploadWork(uploadFileLink: UploadFileLink): Result {
        uploadFileLink.logWorkState("UploadCleanupWorker clean")
        coRunCatchingException {
            workManager.enqueueUniqueWork(
                userId.uniqueUploadThrottleWorkName,
                ExistingWorkPolicy.KEEP,
                UploadThrottleWorker.getWorkRequest(userId)
            ).await()
        }.onFailure { error ->
            error.log(uploadFileLink.logTag(), "Cannot enqueue UploadThrottleWorker")
        }
        uploadFileLink.uriString?.let { uriString ->
            reportUploadFinished(
                userId = userId,
                uriString = uriString,
                result = if (isCancelled) {
                    UploadSourceResult.Cancelled(uploadFileLink)
                } else {
                    UploadSourceResult.Failed(reason, uploadFileLink)
                }
            ).onFailure { error ->
                CoreLogger.w(uploadFileLink.logTag(), error, "Upload source handler failed")
            }
        }
        updateUploadState(uploadFileLink.id, UploadState.CLEANUP).getOrThrow()
        announceUploadEvent(
            uploadFileLink = uploadFileLink,
            uploadEvent = Event.Upload(
                state = if (isCancelled) {
                    Event.Upload.UploadState.UPLOAD_CANCELLED
                } else {
                    Event.Upload.UploadState.UPLOAD_FAILED
                },
                uploadFileLinkId = uploadFileLink.id,
                percentage = Percentage(0),
                shouldShow = uploadFileLink.shouldAnnounceEvent,
                reason = reason,
            )
        )
        itemLifecycle.finished(
            flow = ItemLifecycle.Flow.UPLOAD,
            id = uploadFileLink.id.toString(),
            outcome = if (isCancelled) ItemLifecycle.Outcome.CANCELLED else ItemLifecycle.Outcome.FAILED,
        )
        uploadSdkManager.cancel(uploadFileLink.id)
        removeUploadFile(uploadFileLink).onFailure { error ->
            error.log(uploadFileLink.logTag(), "Cannot remove file")
        }
        uploadFileLink.uriString?.let { uriString ->
            releaseUploadUri(uriString).getOrNull(uploadFileLink.logTag(), "Cannot release uri")
        }
        return Result.success()
    }

    companion object {
        fun getWorkRequest(
            userId: UserId,
            uploadFileLinkId: Long,
            isCancelled: Boolean = false,
            reason: Event.Upload.Reason? = null,
            tags: List<String> = emptyList(),
        ): OneTimeWorkRequest =
            OneTimeWorkRequest.Builder(UploadCleanupWorker::class.java)
                .setInputData(
                    Data.Builder()
                        .putString(KEY_USER_ID, userId.id)
                        .putLong(KEY_UPLOAD_FILE_LINK_ID, uploadFileLinkId)
                        .putBoolean(KEY_IS_CANCELLED, isCancelled)
                        .putString(KEY_REASON, reason?.serialize())
                        .build()
                )
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .addTags(listOf(userId.id) + tags)
                .build()
    }
}
