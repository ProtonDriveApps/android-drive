/*
 * Copyright (c) 2024 Proton AG.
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
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.entity.LoggerLevel
import me.proton.core.drive.base.data.workmanager.addTags
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.linkupload.domain.entity.NetworkTypeProviderType
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.extension.parentLinkId
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLink
import me.proton.core.drive.linkupload.domain.usecase.IncrementAttempts
import me.proton.core.drive.linkupload.domain.usecase.sdk.ResolveNameConflict
import me.proton.core.drive.upload.data.exception.UploadCleanupException
import me.proton.core.drive.upload.data.extension.getFileSize
import me.proton.core.drive.upload.data.extension.isRetryable
import me.proton.core.drive.upload.data.extension.log
import me.proton.core.drive.upload.data.extension.logTag
import me.proton.core.drive.upload.data.extension.retryOrAbort
import me.proton.core.drive.upload.data.extension.setSize
import me.proton.core.drive.upload.data.extension.uniqueUploadWorkName
import me.proton.core.drive.upload.data.provider.NetworkTypeProvider
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_CONTENT_DIGEST
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_SIZE
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_UPLOAD_FILE_LINK_ID
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_URI_STRING
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_USER_ID
import me.proton.core.drive.upload.domain.exception.UploadNotFoundException
import me.proton.core.drive.upload.domain.manager.UploadErrorManager
import me.proton.core.drive.upload.domain.manager.UploadSdkManager
import me.proton.core.drive.upload.domain.usecase.UploadFile
import me.proton.core.drive.upload.domain.usecase.sdk.ResolveContentSizeMismatch
import me.proton.core.drive.worker.domain.entity.Constraint
import me.proton.core.drive.worker.domain.usecase.WorkerRuns
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkError
import me.proton.drive.sdk.UploadAbortedException
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit

@HiltWorker
@OptIn(ExperimentalCoroutinesApi::class)
class UploadFileSdkWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    workManager: WorkManager,
    broadcastMessages: BroadcastMessages,
    getUploadFileLink: GetUploadFileLink,
    uploadErrorManager: UploadErrorManager,
    private val uploadFile: UploadFile,
    private val resolveNameConflict: ResolveNameConflict,
    private val resolveContentSizeMismatch: ResolveContentSizeMismatch,
    private val uploadSdkManager: UploadSdkManager,
    private val incrementAttempts: IncrementAttempts,
    private val cleanupWorkers: CleanupWorkers,
    private val networkTypeProviders: @JvmSuppressWildcards Map<NetworkTypeProviderType, NetworkTypeProvider>,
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
    private val uriString = requireNotNull(inputData.getString(KEY_URI_STRING))

    override val runtimeConstraints: Flow<Constraint.Runtime> = networkNotAllowed(networkTypeProviders)

    override suspend fun doLimitedRetryUploadWork(uploadFileLink: UploadFileLink): Result {
        uploadFileLink.logWorkState("Uploading via SDK (size = ${uploadFileLink.size})")
        awaitAllowedNetwork(networkTypeProviders, uploadFileLink)
        requireNotNull(networkTypeProviders[uploadFileLink.networkTypeProviderType])
            .reportUsage(uploadFileLink.parentLinkId)
        return uploadFile(
            uploadFileLink = uploadFileLink,
            uriString = uriString,
        ) { size ->
            setSize(size.value)
        }.fold(
            onFailure = { error ->
                if (error is FileNotFoundException) {
                    setUploadAsCancelled()
                    error.log(
                        tag = uploadFileLink.logTag(),
                        message = "File does not exist anymore, cancelling upload",
                        level = LoggerLevel.WARNING,
                    )
                    throw UploadCleanupException(error, uploadFileLink.name)
                }
                if (error.handle(uploadFileLink)) {
                    Result.failure()
                } else {
                    uploadFileLink.retryOrAbort(
                        retryable = error.isRetryable,
                        canRetry = canRetry(),
                        error = error,
                        message = "Uploading via SDK failed"
                    )
                }
            },
            onSuccess = { uploaded ->
                CoreLogger.i(uploadFileLink.logTag(), "Upload via sdk succeed")
                itemLifecycle.finished(
                    flow = ItemLifecycle.Flow.UPLOAD,
                    id = uploadFileLink.id.toString(),
                    outcome = ItemLifecycle.Outcome.SUCCEEDED,
                )
                Result.success(uploadedData(uploadFileLink.size?.value ?: 0, uploaded.contentDigest))
            }
        )
    }

    private fun uploadedData(size: Long, contentDigest: String?): Data = Data.Builder()
        .putLong(KEY_SIZE, size)
        .apply { contentDigest?.let { digest -> putString(KEY_CONTENT_DIGEST, digest) } }
        .build()

    private suspend fun Throwable.handle(uploadFileLink: UploadFileLink): Boolean {
        if (uploadFileLink.attempts >= configurationProvider.uploadMaxRetries) {
            CoreLogger.w(
                tag = uploadFileLink.logTag(),
                message = "Max upload retries reached (${uploadFileLink.attempts}), giving up",
            )
            return false
        }
        return when (this) {
            is UploadNotFoundException -> {
                log(
                    tag = logTag(),
                    message = "Upload not found, maybe after the app restarted",
                    level = LoggerLevel.INFO,
                )
                uploadFileLink.recreateFileSdk()
                true
            }

            is UploadAbortedException -> {
                when (val data = error?.additionalData) {
                    is ProtonSdkError.Data.NodeNameConflict -> {
                        resolveNameConflict(uploadFileLink, data).fold(
                            onFailure = { error ->
                                error.addSuppressed(this)
                                error.log(uploadFileLink.logTag(), "Failed to resolve name conflict, will not retry")
                                false
                            },
                            onSuccess = {
                                log(
                                    tag = uploadFileLink.logTag(),
                                    message = "Retrying upload after resolving name conflict",
                                    level = LoggerLevel.INFO,
                                )
                                uploadSdkManager.cancel(uploadFileLink.id)
                                uploadFileLink.recreateFileSdk()
                                true
                            }
                        )
                    }
                    is ProtonSdkError.Data.ContentSizeMismatch -> {
                        resolveContentSizeMismatch(uploadFileLink, data).fold(
                            onFailure = { error ->
                                error.addSuppressed(this)
                                error.log(
                                    tag = uploadFileLink.logTag(),
                                    message = "Failed to resolve content size mismatch, " +
                                            "will not retry, size ${uploadFileLink.getFileSize()}",
                                )
                                false
                            },
                            onSuccess = {
                                CoreLogger.i(
                                    tag = uploadFileLink.logTag(),
                                    message = "Retrying upload after resolving content size mismatch",
                                )
                                uploadSdkManager.cancel(uploadFileLink.id)
                                uploadFileLink.recreateFileSdk()
                                true
                            }
                        )
                    }

                    else -> {
                        val errorCause = cause
                        if (errorCause?.isRetryable == true) {
                            val type = (errorCause as? ProtonDriveSdkException)?.error?.type
                                ?: errorCause.javaClass.simpleName
                            CoreLogger.i(
                                tag = uploadFileLink.logTag(),
                                message = "Retrying upload after $type",
                            )
                            uploadSdkManager.cancel(uploadFileLink.id)
                            uploadFileLink.recreateFileSdk()
                            true
                        } else {
                            false
                        }
                    }
                }
            }

            else -> false
        }
    }


    private val UploadAbortedException.error: ProtonSdkError?
        get() {
            val abortCause = cause
            return if (abortCause is ProtonDriveSdkException) {
                abortCause.error
            } else {
                null
            }
    }

    private suspend fun UploadFileLink.recreateFileSdk() {
        incrementAttempts(id).getOrNull(logTag(), "Cannot increment attempts")
        val networkType =
            requireNotNull(networkTypeProviders[networkTypeProviderType])
                .get(parentLinkId)
        FileUploadFlow.RecreateFileSdk(
            workManager,
            this@UploadFileSdkWorker.userId,
            this.id,
            networkType,
            cleanupWorkers,
        ).enqueueWork(
            uploadTags = listOf(uploadFileLinkId.uniqueUploadWorkName),
            uriString = requireNotNull(this.uriString),
        )
    }

    companion object {
        fun getWorkRequest(
            userId: UserId,
            uploadFileLinkId: Long,
            uriString: String,
            networkType: NetworkType,
            tags: List<String> = emptyList(),
        ): OneTimeWorkRequest =
            OneTimeWorkRequest.Builder(UploadFileSdkWorker::class.java)
                .setInputData(
                    Data.Builder()
                        .putString(KEY_USER_ID, userId.id)
                        .putLong(KEY_UPLOAD_FILE_LINK_ID, uploadFileLinkId)
                        .putString(KEY_URI_STRING, uriString)
                        .build()
                )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(networkType)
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
