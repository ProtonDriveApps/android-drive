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
package me.proton.core.drive.upload.data.manager

import android.content.Context
import androidx.lifecycle.asFlow
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import androidx.work.await
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.data.workmanager.getLong
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.log.LogTag.NOTIFICATION
import me.proton.core.drive.base.domain.log.LogTag.UPLOAD
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.tryFinally
import me.proton.core.drive.link.domain.entity.Folder
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linkupload.domain.entity.NetworkTypeProviderType
import me.proton.core.drive.linkupload.domain.entity.UploadBulk
import me.proton.core.drive.linkupload.domain.entity.UploadFileDescription
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.entity.UploadState
import me.proton.core.drive.linkupload.domain.extension.userId
import me.proton.core.drive.linkupload.domain.usecase.GetUploadFileLinksPaged
import me.proton.core.drive.linkupload.domain.usecase.RemoveAllUploadFileLinks
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.upload.data.extension.logTag
import me.proton.core.drive.upload.data.extension.uniqueUploadWorkName
import me.proton.core.drive.upload.data.usecase.BroadcastFilesBeingUploaded
import me.proton.core.drive.upload.data.worker.CreateUploadFileLinkWorker
import me.proton.core.drive.upload.data.worker.UploadEventWorker
import me.proton.core.drive.upload.data.worker.UploadThrottleWorker
import me.proton.core.drive.upload.data.worker.WorkerKeys.KEY_SIZE
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.manager.UploadWorkManager
import me.proton.core.drive.upload.domain.usecase.AnnounceUploadEvent
import me.proton.core.drive.upload.domain.usecase.CancelUploadBulks
import me.proton.core.drive.upload.domain.usecase.CreateUploadFile
import me.proton.core.drive.upload.domain.usecase.RemoveUploadFileAndAnnounceCancelled
import me.proton.core.drive.upload.domain.usecase.ReportUploadFinished
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

class UploadWorkManagerImpl @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val workManager: WorkManager,
    private val getUploadFileLinks: GetUploadFileLinksPaged,
    private val broadcastMessages: BroadcastMessages,
    private val broadcastFilesBeingUploaded: BroadcastFilesBeingUploaded,
    private val createUploadFile: CreateUploadFile,
    private val announceUploadEvent: AnnounceUploadEvent,
    private val configurationProvider: ConfigurationProvider,
    private val removeUploadFileAndAnnounceCancelled: RemoveUploadFileAndAnnounceCancelled,
    private val removeAllUploadFileLinks: RemoveAllUploadFileLinks,
    private val itemLifecycle: ItemLifecycle,
    private val cancelUploadBulks: CancelUploadBulks,
    private val reportUploadFinished: ReportUploadFinished,
) : UploadWorkManager {

    override suspend fun upload(
        parentFolderContext: FolderContext,
        shareId: ShareId,
        uploadFileDescriptions: List<UploadFileDescription>,
        shouldDeleteSource: Boolean,
        networkTypeProviderType: NetworkTypeProviderType,
        shouldAnnounceEvent: Boolean,
        priority: Long,
        shouldBroadcastErrorMessage: Boolean,
    ): List<UploadFileLink> = withContext(NonCancellable) {
        val uploadFileLinks = createUploadFile(
            parentFolderContext = parentFolderContext,
            shareId = shareId,
            uploadFileDescriptions = uploadFileDescriptions,
            shouldDeleteSourceUri = shouldDeleteSource,
            networkTypeProviderType = networkTypeProviderType,
            shouldAnnounceEvent = shouldAnnounceEvent,
            priority = priority,
            shouldBroadcastErrorMessage = shouldBroadcastErrorMessage,
        )
            .onFailure { error ->
                error.log(
                    tag = UPLOAD,
                    message = "Create upload file failed"
                )
            }
            .onSuccess { uploadFileLinks ->
                if (shouldAnnounceEvent) {
                    uploadFileLinks.forEach { uploadFileLink ->
                        announceUploadEvent(uploadFileLink, newUploadEvent(uploadFileLink.id))
                    }
                }
            }.getOrNull().orEmpty()
        if (uploadFileLinks.isNotEmpty()) {
            workManager.enqueueUpload(parentFolderContext.userId, shouldAnnounceEvent)
        }
        uploadFileLinks
    }

    override suspend fun upload(
        uploadBulk: UploadBulk,
        folder: Folder,
        showPreparingUpload: Boolean,
        showFilesBeingUploaded: Boolean,
    ) {
        workManager.enqueueUniqueWork(
            folder.id.uniqueUploadBulkWorkName,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            CreateUploadFileLinkWorker.getWorkRequest(
                uploadBulk = uploadBulk,
                folderName = folder.name,
                showFilesBeingUploaded = showFilesBeingUploaded,
                tags = listOf(uploadBulk.userId.uniqueUploadBulkTag),
            ),
        )
        if (showPreparingUpload) {
            broadcastMessages(
                userId = uploadBulk.userId,
                message = appContext.getString(I18N.string.files_upload_preparing),
                type = BroadcastMessage.Type.INFO,
            )
        }
    }

    override suspend fun cancel(uploadFileLink: UploadFileLink): Unit = with(uploadFileLink) {
        workManager.cancelAllWorkByTag(id.uniqueUploadWorkName).await()
        CoreLogger.i(uploadFileLink.logTag(), "Cleaning")
        withContext(NonCancellable) {
            removeUploadFileAndAnnounceCancelled(uploadFileLink).getOrThrow()
            logCancelled(listOf(uploadFileLink))
        }
    }

    override suspend fun cancelAll(userId: UserId) = withContext(Job() + Dispatchers.IO) {
        workManager.cancelUniqueWork(userId.uniqueUploadEventWorkName).await()
        workManager.cancelAllByTag(userId.uniqueUploadBulkTag)
        cancelAll(
            uploadFileLinks = { getUploadFileLinks(userId) },
            removeUnprocessed = { removeAllUploadFileLinks(userId, UploadState.UNPROCESSED) },
            cancelBulks = { cancelUploadBulks(userId) },
        )
    }

    override suspend fun waitUploadEventWorkerToFinish(userId: UserId) {
        workManager.getWorkInfosForUniqueWorkLiveData(userId.uniqueUploadEventWorkName)
            .asFlow()
            .transform { workInfoList ->
                workInfoList.firstOrNull()?.state?.let { state ->
                    if (state.isFinished) {
                        emit(Unit)
                    }
                } ?: emit(Unit)
            }
            .first()
    }

    override suspend fun cancelAllByVolume(userId: UserId, volumeId: VolumeId) = withContext(Job() + Dispatchers.IO) {
        workManager.cancelAllByTag(userId.uniqueUploadBulkTag)
        cancelAll(
            uploadFileLinks = { getUploadFileLinks(userId, volumeId) },
            removeUnprocessed = { removeAllUploadFileLinks(userId, volumeId, UploadState.UNPROCESSED) },
            cancelBulks = { cancelUploadBulks(userId) },
        )
    }

    override suspend fun cancelAllByFolder(userId: UserId, folderId: FolderId) = withContext(Job() + Dispatchers.IO) {
        workManager.cancelUniqueWork(folderId.uniqueUploadBulkWorkName).await()
        cancelAll(
            uploadFileLinks = { getUploadFileLinks(userId, folderId) },
            removeUnprocessed = { removeAllUploadFileLinks(userId, folderId, UploadState.UNPROCESSED) },
            cancelBulks = { cancelUploadBulks(userId, folderId) },
        )
    }

    override suspend fun cancelAllByFolderAndUris(folderId: FolderId, uriStrings: List<String>) {
        cancelAll(
            uploadFileLinks = { getUploadFileLinks(folderId, uriStrings) },
            removeUnprocessed = { removeAllUploadFileLinks(folderId, uriStrings, UploadState.UNPROCESSED) },
        )
    }

    private suspend fun cancelAll(
        uploadFileLinks: suspend () -> List<UploadFileLink>,
        removeUnprocessed: suspend () -> Unit,
        cancelBulks: suspend () -> Result<Unit> = { Result.success(Unit) },
    ) {
        val unprocessed = uploadFileLinks().unprocessed()
        tryFinally(
            block = { reportCancelled(unprocessed) },
            cleanup = {
                withContext(NonCancellable) {
                    cancelBulks().onFailure { error -> error.log(UPLOAD, "Cannot cancel upload bulks") }
                    removeUnprocessed()
                    logCancelled(unprocessed)
                    cancelEach(uploadFileLinks())
                }
            },
        )
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun cancelEach(uploadFileLinks: List<UploadFileLink>) {
        val errors = uploadFileLinks.mapNotNull { uploadFileLink ->
            try {
                cancel(uploadFileLink)
                null
            } catch (error: Throwable) {
                error
            }
        }
        errors.firstOrNull()?.let { error ->
            errors.drop(1).forEach { other -> error.addSuppressed(other) }
            throw error
        }
    }

    private fun List<UploadFileLink>.unprocessed() = filter { uploadFileLink ->
        uploadFileLink.state == UploadState.UNPROCESSED
    }

    private suspend fun reportCancelled(uploadFileLinks: List<UploadFileLink>) =
        uploadFileLinks.forEach { uploadFileLink ->
            uploadFileLink.uriString?.let { uriString ->
                reportUploadFinished(uploadFileLink.userId, uriString, UploadSourceResult.Cancelled(uploadFileLink))
                    .onFailure { error ->
                        CoreLogger.w(uploadFileLink.logTag(), error, "Upload source handler failed")
                    }
            }
        }

    private fun logCancelled(uploadFileLinks: List<UploadFileLink>) = uploadFileLinks.forEach { uploadFileLink ->
        itemLifecycle.finished(
            flow = ItemLifecycle.Flow.UPLOAD,
            id = uploadFileLink.id.toString(),
            outcome = ItemLifecycle.Outcome.CANCELLED,
        )
    }

    override fun getProgressFlow(uploadFileLink: UploadFileLink): Flow<Percentage>? {
        return if (uploadFileLink.state != UploadState.UPLOADING_BLOCKS) {
            null
        } else {
            //workManager.pruneWork()
            flow {
                val uploadFileLinkSize = uploadFileLink.size?.value ?: 0L
                if (uploadFileLinkSize > 0L) {
                    emitAll(
                        workManager.getWorkInfosByTagLiveData(uploadFileLink.id.uniqueUploadWorkName)
                            .asFlow()
                            .transform { workInfos ->
                                emit(
                                    Percentage(
                                        workInfos
                                            .sumOf { workInfo -> workInfo.getLong(KEY_SIZE) }
                                            .toFloat()
                                            .div(uploadFileLinkSize)
                                    )
                                )
                            }
                    )
                }
            }
        }
    }

    override fun broadcastFilesBeingUploaded(
        folder: Folder,
        uriStrings: List<String>,
        uploadFileLinks: List<UploadFileLink>,
    ) =
        broadcastFilesBeingUploaded(
            userId = folder.userId,
            folderName = folder.name,
            uriStringSize = uriStrings.size,
            uploadFileLinksSize = uploadFileLinks.size,
        )

    override fun broadcastUploadLimitReached(userId: UserId) =
        broadcastMessages(
            userId = userId,
            message = appContext.getString(
                I18N.string.files_upload_limit_reached,
                configurationProvider.uploadLimitThreshold,
            ),
            type = BroadcastMessage.Type.WARNING,
        )

    private fun newUploadEvent(uploadFileLinkId: Long) = Event.Upload(
        state = Event.Upload.UploadState.NEW_UPLOAD,
        uploadFileLinkId = uploadFileLinkId,
        percentage = Percentage(0),
        shouldShow = true,
    )

    internal companion object {
        const val TAG_UPLOAD_WORKER = "upload_worker"
    }
}

internal val UserId.uniqueUploadEventWorkName: String get() = "upload_notification_event=$id"
internal val UserId.uniqueUploadThrottleWorkName: String get() = "upload_throttle=$id"
internal val UserId.uniqueUploadBulkTag: String get() = "upload_bulk=$id"
internal val FolderId.uniqueUploadBulkWorkName: String get() = "upload_bulk_folder=$id"

internal suspend fun WorkManager.enqueueUpload(
    userId: UserId,
    shouldAnnounceEvent: Boolean = true,
    tags: Set<String> = emptySet(),
) {
    if (shouldAnnounceEvent) {
        enqueueUniqueWork(
            userId.uniqueUploadEventWorkName,
            ExistingWorkPolicy.REPLACE,
            UploadEventWorker.getWorkRequest(userId, tags.toList())
        )
    } else {
        CoreLogger.d(
            NOTIFICATION,
            "Ignoring enqueue of UploadEventWorker, no announce needed"
        )
    }
    enqueueUniqueWork(
        userId.uniqueUploadThrottleWorkName,
        ExistingWorkPolicy.KEEP,
        UploadThrottleWorker.getWorkRequest(userId, tags.toList())
    ).await()
}

internal suspend fun WorkManager.cancelAllByTag(tag: String) {
    getWorkInfosByTagFlow(tag).first()
        .forEach { workInfo -> cancelWorkById(workInfo.id).await() }
}
