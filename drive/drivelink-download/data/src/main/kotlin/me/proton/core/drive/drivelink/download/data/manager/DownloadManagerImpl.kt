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

package me.proton.core.drive.drivelink.download.data.manager

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import androidx.work.await
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.entity.LoggerLevel.ERROR
import me.proton.core.drive.base.data.entity.LoggerLevel.WARNING
import me.proton.core.drive.base.data.extension.isRetryable
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.exception.SdkQueueTimeoutException
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.data.extension.observeNetworkTypes
import me.proton.core.drive.drivelink.download.data.manager.DownloadManagerImpl.DownloadFileTask
import me.proton.core.drive.drivelink.download.data.worker.DownloadEventWorker
import me.proton.core.drive.drivelink.download.data.worker.FileDownloaderWorker
import me.proton.core.drive.drivelink.download.domain.entity.DownloadFileLink
import me.proton.core.drive.drivelink.download.domain.entity.DownloadParentLink
import me.proton.core.drive.drivelink.download.domain.entity.NetworkType
import me.proton.core.drive.drivelink.download.domain.entity.nodeUid
import me.proton.core.drive.drivelink.download.domain.entity.revisionUid
import me.proton.core.drive.drivelink.download.domain.entity.userId
import me.proton.core.drive.drivelink.download.domain.extension.post
import me.proton.core.drive.drivelink.download.domain.extension.volumeId
import me.proton.core.drive.drivelink.download.domain.manager.DownloadErrorManager
import me.proton.core.drive.drivelink.download.domain.manager.DownloadManager
import me.proton.core.drive.drivelink.download.domain.manager.DownloadSdkManager
import me.proton.core.drive.drivelink.download.domain.manager.PipelineManager
import me.proton.core.drive.drivelink.download.domain.repository.DownloadFileRepository
import me.proton.core.drive.drivelink.download.domain.repository.DownloadParentLinkRepository
import me.proton.core.drive.drivelink.download.domain.usecase.DownloadCleanup
import me.proton.core.drive.drivelink.download.domain.usecase.DownloadFile
import me.proton.core.drive.folder.domain.usecase.GetDescendants
import me.proton.core.drive.link.domain.entity.AlbumContext
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.revisionUid
import me.proton.core.drive.linkdownload.domain.entity.DownloadState
import me.proton.core.drive.linkdownload.domain.extension.downloadStateContext
import me.proton.core.drive.linkdownload.domain.usecase.AreAllAlbumPhotosDownloaded
import me.proton.core.drive.linkdownload.domain.usecase.AreAllFilesDownloaded
import me.proton.core.drive.linkdownload.domain.usecase.SetDownloadState
import me.proton.core.drive.linkoffline.domain.usecase.IsMarkedAsOffline
import me.proton.core.drive.linktrash.domain.usecase.IsLinkOrAnyAncestorTrashed
import me.proton.core.drive.photo.domain.usecase.GetAllAlbumChildren
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.RevisionUid
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException

@Singleton
class DownloadManagerImpl @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val pipelineManager: PipelineManager<DownloadFileTask>,
    private val downloadFileRepository: DownloadFileRepository,
    private val downloadParentLinkRepository: DownloadParentLinkRepository,
    private val downloadFile: DownloadFile,
    private val downloadCleanup: DownloadCleanup,
    private val workManager: WorkManager,
    private val areAllFilesDownloaded: AreAllFilesDownloaded,
    private val setDownloadState: SetDownloadState,
    private val getDescendants: GetDescendants,
    private val isMarkedAsOffline: IsMarkedAsOffline,
    private val configurationProvider: ConfigurationProvider,
    private val getAllAlbumChildren: GetAllAlbumChildren,
    private val areAllAlbumPhotosDownloaded: AreAllAlbumPhotosDownloaded,
    private val downloadErrorManager: DownloadErrorManager,
    private val isLinkOrAnyAncestorTrashed: IsLinkOrAnyAncestorTrashed,
    private val downloadSdkManager: DownloadSdkManager,
    private val itemLifecycle: ItemLifecycle,
) : DownloadManager, DownloadManager.FileDownloader, PipelineManager.TaskProvider<DownloadFileTask> {
    private var userId: UserId? = null
    private val runningTasks = MutableStateFlow(emptySet<DownloadFileTask>())
    private val cancelingFiles = MutableStateFlow(emptySet<NodeUid>())
    private val currentNetworkTypes: MutableStateFlow<Set<NetworkType>> = MutableStateFlow(emptySet())
    private val awaitingCancelCompletion: MutableList<DownloadInfo> = mutableListOf()
    private val mutex = Mutex()

    override suspend fun start(userId: UserId, coroutineContext: CoroutineContext): Result<Unit> =
        coRunCatchingException {
            this.userId = userId
            downloadFileRepository.resetAllState(userId, DownloadFileLink.State.IDLE)
            pipelineManager.start(
                taskProvider = this,
                coroutineContext = coroutineContext,
            ).getOrThrow()
            observeIdleFiles(userId, coroutineContext)
            observeParents(userId, coroutineContext)
            observeNetworkTypes(userId, coroutineContext)
            observeCancelingFiles(coroutineContext)
        }

    override suspend fun stop(userId: UserId): Result<Unit> = coRunCatchingException {
        pipelineManager.stop().getOrThrow()
        if (this.userId == userId) {
            this.userId = null
        }
    }

    override suspend fun download(
        nodeContext: NodeContext,
        priority: Long,
        retryable: Boolean,
        networkType: NetworkType,
    ) = mutex.withLock {
        CoreLogger.d(
            LogTag.DOWNLOAD,
            "download(nodeUid=${nodeContext.nodeUid.linkId.logId()}, priority=$priority, retryable=$retryable, networkType=$networkType)"
        )
        if (nodeContext.isCanceling) {
            CoreLogger.d(
                LogTag.DOWNLOAD,
                "Node ${nodeContext.nodeUid.linkId.logId()} is currently canceling, it should be re-downloaded once cancel is complete"
            )
            awaitingCancelCompletion.add(
                DownloadInfo(
                    nodeContext = nodeContext,
                    priority = priority,
                    retryable = retryable,
                    networkType = networkType,
                )
            )
        } else {
            nodeContext.enqueue(
                priority = priority,
                retryable = retryable,
                networkType = networkType,
            )
        }
        Unit
    }

    override suspend fun cancel(nodeContext: NodeContext) {
        CoreLogger.d(LogTag.DOWNLOAD, "cancel(nodeUid=${nodeContext.nodeUid.linkId.logId()})")
        nodeContext.cancelDownload()
    }

    override suspend fun cancelAll(userId: UserId) {
        pipelineManager.stopPipelines(immediately = true)
        val downloadFileLinks = DownloadFileLink.State.entries.flatMap { state ->
            downloadFileRepository.getAllWithState(userId, state)
        }
        downloadFileRepository.deleteAll(userId)
        downloadFileLinks.forEach { downloadFileLink ->
            downloadFileLink.revisionContext.logFinished(ItemLifecycle.Outcome.CANCELLED)
        }
        downloadParentLinkRepository.deleteAll(userId)
    }

    override fun getProgressFlow(revisionUid: RevisionUid): Flow<Percentage>? =
        runningTasks
            .takeIf { runningTasks -> runningTasks.value.firstOrNull(revisionUid) != null }
            ?.transform { runningTasks ->
                runningTasks
                    .firstOrNull(revisionUid)
                    ?.let { task -> emitAll(task.progress) }
            }

    override suspend fun getNextTask(
        pipelineId: Long,
    ): Result<DownloadFileTask> = coRunCatchingException {
        downloadFileRepository
            .getNextIdleAndUpdate(
                userId = requireNotNull(userId),
                networkTypes = currentNetworkTypes.value,
                state = DownloadFileLink.State.RUNNING,
            )
            ?.let { downloadFileLink ->
                DownloadFileTask(
                    pipelineId = pipelineId,
                    downloadFileLink = downloadFileLink,
                    progress = MutableStateFlow(Percentage(0)),
                    setDownloadState = setDownloadState,
                    downloadFile = downloadFile,
                ).also { task ->
                    runningTasks.value += task
                }
            } ?: throw NoSuchElementException("No download file link found")
    }

    override suspend fun taskCancelled(task: DownloadFileTask, isCancelledByStop: Boolean) {
        withContext(NonCancellable) {
            CoreLogger.d(
                task.downloadFileLink.logTag,
                "taskCancelled pipelineId=${task.pipelineId} isCancelledByStop=$isCancelledByStop"
            )
            downloadErrorManager.post(task.downloadFileLink.revisionContext, CancellationException(), true)
            runningTasks.value -= task
            if (task.downloadFileLink.retryable && !isCancelledByStop && task.downloadFileLink.numberOfRetries < configurationProvider.maxApiAutoRetries) {
                downloadFileRepository.updateStateToFailed(task.downloadFileLink.id)
                startFileDownloaderWorker(task.downloadFileLink.userId)
                setDownloadState(task.downloadFileLink.revisionContext, DownloadState.Error)
            } else {
                cancelFileDownload(
                    revisionContext = task.downloadFileLink.revisionContext,
                    downloadFileId = task.downloadFileLink.id,
                    isCancelledByStop = isCancelledByStop,
                )
            }
        }
    }

    override suspend fun taskCompleted(task: DownloadFileTask, throwable: Throwable?) {
        if (throwable == null) {
            taskCompleteSuccessfully(task)
        } else {
            taskCompletedWithException(task, throwable)
        }
    }

    private suspend fun taskCompleteSuccessfully(task: DownloadFileTask) {
        CoreLogger.d(task.downloadFileLink.logTag, "taskCompleted pipelineId=${task.pipelineId}")
        setDownloadState(task.downloadFileLink.revisionContext, DownloadState.Ready)
        downloadSdkManager.close(task.downloadFileLink.revisionUid)
        runningTasks.value -= task
        downloadFileRepository.delete(task.downloadFileLink.id)
        task.downloadFileLink.revisionContext.logFinished(ItemLifecycle.Outcome.SUCCEEDED)
    }

    private suspend fun taskCompletedWithException(task: DownloadFileTask, throwable: Throwable) {
        // Like taskCancelled: a stopped pipeline must not leave the file RUNNING
        withContext(NonCancellable) {
            val retry = task.downloadFileLink.retryable &&
                throwable.isDownloadRetryable &&
                task.downloadFileLink.numberOfRetries < configurationProvider.maxApiAutoRetries
            throwable.log(
                tag = task.downloadFileLink.logTag,
                message = "taskCompleted pipelineId=${task.pipelineId}",
                level = WARNING.takeIf { throwable is SdkQueueTimeoutException }
            )
            setDownloadState(task.downloadFileLink.revisionContext, DownloadState.Error)
            // Error handlers may cancel the file (e.g. when it no longer exists); once the task is no
            // longer running, that cannot stop this pipeline while it finishes the failed task
            runningTasks.value -= task
            downloadErrorManager.post(task.downloadFileLink.revisionContext, throwable)

            if (retry) {
                downloadFileRepository.updateStateToFailed(task.downloadFileLink.id)
                startFileDownloaderWorker(task.downloadFileLink.userId)
            } else {
                downloadFileCleanup(task.downloadFileLink.revisionContext)
                downloadFileRepository.delete(task.downloadFileLink.id)
                task.downloadFileLink.revisionContext.logFinished(ItemLifecycle.Outcome.FAILED)
            }
        }
    }

    private fun RevisionContext.logFinished(outcome: ItemLifecycle.Outcome) =
        itemLifecycle.finished(ItemLifecycle.Flow.DOWNLOAD, nodeUid.linkId, outcome)

    private suspend fun NodeContext.enqueue(
        priority: Long,
        retryable: Boolean,
        networkType: NetworkType,
    ) = when (this) {
        is RevisionContext -> downloadFile(
            revisionContext = this,
            priority = priority,
            retryable = retryable,
            networkType = networkType,
        )

        is FolderContext -> downloadFolder(
            folderContext = this,
            priority = priority,
            retryable = retryable,
            networkType = networkType,
        )

        is AlbumContext -> downloadAlbum(
            albumContext = this,
            priority = priority,
            retryable = retryable,
            networkType = networkType,
        )

        is FileContext -> error(
            "Downloading a file needs a revision, got FileContext for ${nodeUid.linkId.logId()}"
        )
    }.also {
        startFileDownloaderWorker(userId)
        startDownloadEventWorker(userId)
    }

    private suspend fun downloadFile(
        revisionContext: RevisionContext,
        priority: Long,
        retryable: Boolean,
        networkType: NetworkType,
        state: DownloadFileLink.State = DownloadFileLink.State.IDLE,
    ) {
        downloadFileRepository.add(
            DownloadFileLink(
                id = 0,
                revisionContext = revisionContext,
                priority = priority,
                retryable = retryable,
                state = state,
                numberOfRetries = 0,
                networkType = networkType,
            )
        )
        itemLifecycle.accepted(ItemLifecycle.Flow.DOWNLOAD, revisionContext.nodeUid.linkId)
    }

    private suspend fun downloadFolder(
        folderContext: FolderContext,
        priority: Long,
        retryable: Boolean,
        networkType: NetworkType,
    ) {
        getDescendants(
            folderContext = folderContext,
            refresh = true,
            includeProtonCloudFiles = false,
        ).onFailure { error ->
            error.log(LogTag.DOWNLOAD, "Failed to get descendants", ERROR)
        }.getOrNull()
            ?.filter { descendant ->
                !isLinkOrAnyAncestorTrashed(descendant.userId, descendant.nodeUid)
            }
            ?.let { descendants ->
                CoreLogger.d(LogTag.DOWNLOAD, "downloadFolder descendants=${descendants.size}")
                if (descendants.isNotEmpty()) {
                    setDownloadState(folderContext.downloadStateContext, DownloadState.Downloading)
                    downloadParentLinkRepository.add(
                        DownloadParentLink(
                            id = 0L,
                            nodeContext = folderContext,
                            priority = priority,
                            retryable = retryable,
                        )
                    )
                } else {
                    setDownloadState(folderContext.downloadStateContext, DownloadState.Ready)
                }
                descendants.forEach { descendant ->
                    when (descendant) {
                        is RevisionContext -> downloadFile(
                            revisionContext = descendant,
                            priority = priority,
                            retryable = retryable,
                            networkType = networkType,
                        )

                        is FolderContext -> {
                            setDownloadState(
                                descendant.downloadStateContext,
                                DownloadState.Downloading,
                            )
                            downloadParentLinkRepository.add(
                                DownloadParentLink(
                                    id = 0L,
                                    nodeContext = descendant,
                                    priority = priority,
                                    retryable = retryable,
                                )
                            )
                        }

                        else -> error("Unexpected descendant context: ${descendant.javaClass.name}")
                    }
                }
            }
    }

    private suspend fun downloadAlbum(
        albumContext: AlbumContext,
        priority: Long,
        retryable: Boolean,
        networkType: NetworkType,
    ) {
        getAllAlbumChildren(
            albumContext = albumContext,
            refresh = true,
        ).getOrNull(LogTag.DOWNLOAD)
            ?.let { photos ->
                if (photos.isNotEmpty()) {
                    setDownloadState(albumContext.downloadStateContext, DownloadState.Downloading)
                    downloadParentLinkRepository.add(
                        DownloadParentLink(
                            id = 0L,
                            nodeContext = albumContext,
                            priority = priority,
                            retryable = retryable,
                        )
                    )
                } else {
                    setDownloadState(albumContext.downloadStateContext, DownloadState.Ready)
                }
                photos.forEach { photo ->
                    when (photo) {
                        is RevisionContext -> downloadFile(
                            revisionContext = photo,
                            priority = priority,
                            retryable = retryable,
                            networkType = networkType,
                        )

                        else -> error("Unexpected album child context: ${photo.javaClass.name}")
                    }
                }
            }
    }

    private suspend fun NodeContext.cancelDownload() = when (this) {
        is RevisionContext -> cancelFileDownload(this)
            .getOrNull(logTag, "Failed to cancel file download")

        is FolderContext -> cancelFolderDownload(this)
        is AlbumContext -> cancelAlbumDownload(this)
        is FileContext -> error(
            "Cancelling a file download needs a revision, got FileContext for ${nodeUid.linkId.logId()}"
        )
    }

    private val NodeContext.isCanceling: Boolean get() = cancelingFiles.value.contains(nodeUid)

    private suspend fun cancelFileDownload(
        revisionContext: RevisionContext,
    ) = mutex.withLock {
        cancelFileDownloadInternal(revisionContext)
    }

    private suspend fun cancelFileDownload(
        revisionContext: RevisionContext,
        downloadFileId: Long,
        isCancelledByStop: Boolean,
    ) = mutex.withLock {
        cancelFileDownloadInternal(
            revisionContext = revisionContext,
            downloadFileId = downloadFileId,
            isCancelledByStop = isCancelledByStop,
        )
    }

    private suspend fun cancelFileDownloadInternal(
        revisionContext: RevisionContext,
    ) = cancelFileDownloadInternal(
        revisionContext = revisionContext,
        shouldCleanup = true,
    ) {
        downloadFileRepository.delete(revisionContext)
    }

    private suspend fun cancelFileDownloadInternal(
        revisionContext: RevisionContext,
        downloadFileId: Long,
        isCancelledByStop: Boolean,
    ) = cancelFileDownloadInternal(
        revisionContext = revisionContext,
        shouldCleanup = isCancelledByStop,
    ) {
        downloadFileRepository.delete(downloadFileId)
        // A stopped task always finishes here, even if its record is already gone (a deleted
        // link removes it along with the link).
        true
    }

    private suspend fun cancelFileDownloadInternal(
        revisionContext: RevisionContext,
        shouldCleanup: Boolean,
        deleteFromRepository: suspend () -> Boolean,
    ) = coRunCatchingException(NonCancellable) {
        val nodeUid = revisionContext.nodeUid
        runningTasks.value.firstOrNull(nodeUid)?.let { task ->
            cancelingFiles.value += nodeUid
            CoreLogger.d(revisionContext.logTag, "Stopping file download task")
            pipelineManager.stopPipeline(task.pipelineId)
            return@coRunCatchingException
        }
        if (shouldCleanup) {
            downloadFileCleanup(revisionContext)
        }
        // Callers cancel files that may not be downloading (a deleted link, an offline toggle):
        // such a cancel finishes a download only if one was recorded.
        if (deleteFromRepository()) {
            revisionContext.logFinished(ItemLifecycle.Outcome.CANCELLED)
        }
        cancelingFiles.value -= nodeUid
    }

    private suspend fun downloadFileCleanup(
        revisionContext: RevisionContext,
    ) = withContext(Dispatchers.IO) {
        downloadCleanup(revisionContext).onSuccess {
            CoreLogger.d(revisionContext.logTag, "File download cleanup successful")
        }.onFailure { error ->
            error.log(revisionContext.logTag, "File download cleanup failed")
        }
    }

    private suspend fun cancelFolderDownload(
        folderContext: FolderContext,
    ) = coRunCatchingException {
        mutex.withLock {
            downloadCleanup(folderContext)
            downloadParentLinkRepository.delete(folderContext.userId, folderContext.nodeUid)
            getDescendants(
                folderContext = folderContext,
                refresh = false,
                includeProtonCloudFiles = false,
            ).onFailure { error ->
                error.log(LogTag.DOWNLOAD, "Failed to get descendants", ERROR)
            }.getOrNull()
                ?.filter { descendant ->
                    isMarkedAsOffline(descendant.userId, descendant.nodeUid).not()
                }
                ?.forEach { descendant ->
                    when (descendant) {
                        is RevisionContext -> cancelFileDownloadInternal(descendant)

                        is FolderContext -> let {
                            downloadCleanup(descendant)
                            downloadParentLinkRepository.delete(descendant.userId, descendant.nodeUid)
                        }

                        else -> error("Unexpected descendant context: ${descendant.javaClass.name}")
                    }
                }
        }
    }

    private suspend fun cancelAlbumDownload(
        albumContext: AlbumContext,
    ) = coRunCatchingException {
        mutex.withLock {
            downloadCleanup(albumContext)
            downloadParentLinkRepository.delete(albumContext.userId, albumContext.nodeUid)
            getAllAlbumChildren(
                albumContext = albumContext,
                refresh = false,
            ).getOrNull(LogTag.DOWNLOAD)
                ?.forEach { photo ->
                    when (photo) {
                        is RevisionContext -> cancelFileDownloadInternal(photo)
                        else -> error("Unexpected album child context: ${photo.javaClass.name}")
                    }
                }
        }
    }

    private suspend fun removeDownloadedParents(userId: UserId) {
        downloadParentLinkRepository
            .getAllParentLinks(userId)
            .forEach { downloadParentLink: DownloadParentLink ->
                val nodeContext = downloadParentLink.nodeContext
                val nodeUid = nodeContext.nodeUid
                val allDownloaded = when (nodeContext) {
                    is FolderContext -> coRunCatchingException {
                        areAllFilesDownloaded(userId, nodeUid)
                    }.getOrNull()

                    is AlbumContext -> coRunCatchingException {
                        areAllAlbumPhotosDownloaded(userId, nodeUid)
                    }.getOrNull()

                    else -> error("Unexpected parent context: ${nodeContext.javaClass.name}")
                }
                when (allDownloaded) {
                    null -> Unit
                    true -> {
                        downloadParentLinkRepository.delete(downloadParentLink.id)
                        setDownloadState(nodeContext.downloadStateContext, DownloadState.Ready)
                    }

                    false -> CoreLogger.d(
                        LogTag.DOWNLOAD,
                        "Not all children are downloaded for ${nodeUid.linkId.logId()}",
                    )
                }
            }
    }

    private fun Set<DownloadFileTask>.firstOrNull(
        nodeUid: NodeUid,
    ): DownloadFileTask? = firstOrNull { task ->
        task.downloadFileLink.nodeUid == nodeUid
    }

    private fun Set<DownloadFileTask>.firstOrNull(
        revisionUid: RevisionUid,
    ): DownloadFileTask? = firstOrNull { task ->
        task.downloadFileLink.revisionUid == revisionUid
    }

    private val NodeContext.logTag: String get() = "${LogTag.DOWNLOAD}.${nodeUid.linkId.logId()}"

    private val DownloadFileLink.logTag: String get() =
        "${LogTag.DOWNLOAD}.${nodeUid.linkId.logId()}"

    private suspend fun startFileDownloaderWorker(userId: UserId) {
        workManager.enqueueUniqueWork(
            FileDownloaderWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            FileDownloaderWorker.getWorkRequest(userId)
        ).await()
    }

    private suspend fun startDownloadEventWorker(userId: UserId) {
        workManager.enqueueUniqueWork(
            DownloadEventWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            DownloadEventWorker.getWorkRequest(userId)
        ).await()
    }

    private fun observeIdleFiles(userId: UserId, coroutineContext: CoroutineContext) {
        downloadFileRepository
            .getCountFlow(userId, DownloadFileLink.State.IDLE)
            .onEach { count ->
                if (count > 0) {
                    pipelineManager
                        .startPipelines()
                        .getOrNull(LogTag.DOWNLOAD, "Failed to start pipelines")
                }
            }
            .launchIn(CoroutineScope(coroutineContext))
    }

    private fun observeParents(userId: UserId, coroutineContext: CoroutineContext) {
        combine(
            downloadParentLinkRepository
                .getCountFlow(userId),
            downloadFileRepository
                .getCountFlow(userId)
        ) { _, _ ->
            removeDownloadedParents(userId)
        }.launchIn(CoroutineScope(coroutineContext))
    }

    private fun observeNetworkTypes(userId: UserId, coroutineContext: CoroutineContext) {
        appContext.observeNetworkTypes
            .distinctUntilChanged()
            .onEach { networkTypes ->
                CoreLogger.i(
                    tag = LogTag.DOWNLOAD,
                    message = "NetworkTypes old=${currentNetworkTypes.value.joinToString()}, " +
                            "new=${networkTypes.joinToString()}",
                )
                pipelineManager.stopPipelines(
                    immediately = true,
                    cause = CancellationException("Network types changed"),
                )
                downloadFileRepository.getCountFlow(
                    userId,
                    DownloadFileLink.State.RUNNING
                ).first { count -> count == 0 }
                currentNetworkTypes.value = networkTypes
                pipelineManager.startPipelines()
            }
            .launchIn(CoroutineScope(coroutineContext))
    }

    private fun observeCancelingFiles(coroutineContext: CoroutineContext) {
        cancelingFiles
            .onEach { cancelingFiles ->
                CoreLogger.d(
                    tag = LogTag.DOWNLOAD,
                    message = buildString {
                        append("Observing canceling files ")
                        append(cancelingFiles.joinToString { nodeUid -> nodeUid.linkId.logId() })
                    }
                )
                val downloadInfos = mutex.withLock {
                    val snapshot = awaitingCancelCompletion
                        .filterNot { (nodeContext, _, _, _) ->
                            cancelingFiles.contains(nodeContext.nodeUid)
                        }
                    awaitingCancelCompletion.removeAll(snapshot)
                    CoreLogger.d(
                        tag = LogTag.DOWNLOAD,
                        message = buildString {
                            append("Observing awaiting cancel completion ")
                            append(
                                awaitingCancelCompletion.joinToString { info ->
                                    info.nodeContext.nodeUid.linkId.logId()
                                }
                            )
                        },
                    )
                    snapshot
                }
                downloadInfos
                    .forEach { downloadInfo ->
                        val nodeContext = downloadInfo.nodeContext
                        CoreLogger.d(
                            tag = LogTag.DOWNLOAD,
                            message = buildString {
                                append("re-download(nodeUid=${nodeContext.nodeUid.linkId.logId()}, ")
                                append("priority=${downloadInfo.priority}, ")
                                append("retryable=${downloadInfo.retryable}, ")
                                append("networkType=${downloadInfo.networkType})")
                            }
                        )
                        nodeContext.enqueue(
                            priority = downloadInfo.priority,
                            retryable = downloadInfo.retryable,
                            networkType = downloadInfo.networkType,
                        )
                }
            }
            .launchIn(CoroutineScope(coroutineContext))
    }

    class DownloadFileTask(
        val pipelineId: Long,
        val downloadFileLink: DownloadFileLink,
        val progress: MutableStateFlow<Percentage>,
        val setDownloadState: SetDownloadState,
        val downloadFile: DownloadFile,
    ) : PipelineManager.Task {
        override suspend fun invoke(isCancelled: () -> Boolean) {
            setDownloadState(downloadFileLink.revisionContext, DownloadState.Downloading)

            downloadFile(
                revisionContext = downloadFileLink.revisionContext,
                progress = progress,
            ).getOrThrow()
        }
    }

    private data class DownloadInfo(
        val nodeContext: NodeContext,
        val priority: Long,
        val retryable: Boolean,
        val networkType: NetworkType,
    )
}

// A queue timeout means the SDK was busy, so the download is worth retrying
private val Throwable.isDownloadRetryable: Boolean
    get() = isRetryable || this is SdkQueueTimeoutException
