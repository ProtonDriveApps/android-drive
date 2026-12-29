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
package me.proton.core.drive.documentsprovider.data.worker

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.announce.event.domain.usecase.AnnounceEvent
import me.proton.core.drive.base.data.entity.LoggerLevel
import me.proton.core.drive.base.data.extension.getDefaultMessage
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.documentsprovider.data.worker.WorkerKeys.KEY_USER_ID
import me.proton.core.drive.documentsprovider.domain.usecase.GetFileUri
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.download.domain.extension.throwable
import me.proton.core.drive.drivelink.download.domain.extension.revisionContext
import me.proton.core.drive.drivelink.download.domain.usecase.GetFile
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.notification.domain.entity.NotificationId
import me.proton.core.drive.worker.data.usecase.TransferDataNotifier
import me.proton.core.util.kotlin.CoreLogger
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import me.proton.core.drive.i18n.R as I18N

abstract class ExportCoroutineWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val getFile: GetFile,
    private val getFileUri: GetFileUri,
    private val configurationProvider: ConfigurationProvider,
    private val broadcastMessages: BroadcastMessages,
    private val announceEvent: AnnounceEvent,
    private val transferDataNotifier: TransferDataNotifier,
) : CoroutineWorker(appContext, workerParams) {
    protected val userId = UserId(requireNotNull(inputData.getString(KEY_USER_ID)) { "User id is required" })
    protected abstract val downloadId: String
    protected abstract val destination: Event.RecentlyAccessed.FilesDownloaded.Destination

    private val transferDataNotification: kotlin.Result<Pair<NotificationId, Notification>> =
        transferDataNotifier(userId = userId, event = Event.TransferData)

    override suspend fun doWork(): Result {
        CoreLogger.d(LogTag.DOCUMENTS_PROVIDER, "Export ${downloadId.logId()} started, attempt $runAttemptCount")
        return try {
            // In the foreground, the system does not stop the export when a job runs out of time.
            setForeground()
            runLocks.computeIfAbsent(id) { Mutex() }.withLock { export() }
        } finally {
            transferDataNotification.getOrNull()
                ?.first
                ?.let { notificationId -> transferDataNotifier.dismissNotification(notificationId) }
        }
    }

    private suspend fun export(): Result {
        showInfo(applicationContext.getString(I18N.string.common_in_app_notification_download_started))
        val driveLinks = getDriveLinks()
        CoreLogger.d(LogTag.DOCUMENTS_PROVIDER, "Export ${downloadId.logId()} has ${driveLinks.size} file(s)")
        val succeeded = mutableListOf<DriveLink>()
        driveLinks.forEach { driveLink ->
            getFile(driveLink.revisionContext, false)
                .transform { state ->
                    when (state) {
                        is GetFile.State.Ready -> emit(kotlin.Result.success(Unit))
                        is GetFile.State.Error -> emit(
                            kotlin.Result.failure(
                                RuntimeException(
                                    "Cannot get file ${driveLink.id.id} (${state.javaClass.simpleName})",
                                    state.throwable,
                                )
                            )
                        )

                        else -> Unit
                    }
                }
                .first()
                .onFailure { error ->
                    error.log(
                        tag = LogTag.DOCUMENTS_PROVIDER,
                        message = "Cannot get file ${driveLink.id.id}",
                    )
                    showError(driveLink)
                    fileHandled(driveLink)
                    return@forEach
                }
            val uri = getFileUri(userId, driveLink.id)
            exportFileUri(uri, driveLink)
                .onSuccess { succeeded.add(driveLink) }
                .onFailure { error ->
                    error.log(LogTag.DOCUMENTS_PROVIDER, "Cannot export file ${driveLink.id.id}")
                    showExportError(error)
                }
            fileHandled(driveLink)
        }
        if (succeeded.isNotEmpty()) {
            showInfo(succeeded.message)
            announceEvent(
                userId = userId,
                event = Event.Download(downloadId, succeeded.size, driveLinks.size)
            )
            announceEvent(
                userId = userId,
                event = Event.RecentlyAccessed.FilesDownloaded(
                    fileIds = succeeded.mapNotNull { driveLink -> driveLink.id as? FileId },
                    destination = destination,
                )
            )
        }
        return Result.success().also { result -> handleResult(result) }
    }

    private val List<DriveLink>.message: String get() = when (size) {
        1 -> applicationContext.getString(
                I18N.string.common_in_app_notification_download_complete,
                first().name,
            )
        else -> applicationContext.resources.getQuantityString(
            I18N.plurals.common_in_app_notification_files_download_complete,
            size,
        ).format(size)
    }

    protected fun showInfo(infoMessage: String) =
        broadcastMessages(
            userId = userId,
            message = infoMessage,
            type = BroadcastMessage.Type.INFO,
        )

    protected fun showError(driveLink : DriveLink.File? = null) {
        val message = driveLink?.let {
            applicationContext.getString(
                I18N.string.common_in_app_notification_downloading_failed,
                driveLink.name,
            )
        } ?: applicationContext.getString(I18N.string.common_in_app_notification_download_failed)
        broadcastMessages(
            userId = userId,
            message = message,
            type = BroadcastMessage.Type.ERROR,
        )
    }

    private fun showExportError(error:Throwable) {
        broadcastMessages(
            userId = userId,
            message = error.getDefaultMessage(applicationContext, configurationProvider.useExceptionMessage),
            type = BroadcastMessage.Type.ERROR,
        )
    }

    // Also when the worker is stopped right after saving the file, so that a rerun does not save it again
    private suspend fun fileHandled(driveLink: DriveLink.File) = withContext(NonCancellable) {
        onFileHandled(driveLink)
    }

    private fun createForegroundInfo(): kotlin.Result<ForegroundInfo> = coRunCatchingException {
        val (notificationId, notification) = transferDataNotification.getOrThrow()
        ForegroundInfo(
            notificationId.id,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    private suspend fun setForeground() {
        createForegroundInfo()
            .getOrNull(LogTag.DOCUMENTS_PROVIDER, "Failed creating foreground info")
            ?.let { foregroundInfo ->
                try {
                    setForeground(foregroundInfo)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalStateException) {
                    // Android does not start a foreground service from the background, the export
                    // then runs as a regular job.
                    e.log(LogTag.DOCUMENTS_PROVIDER, "Failed to set foreground", LoggerLevel.WARNING)
                }
            }
    }

    abstract suspend fun getDriveLinks(): List<DriveLink.File>

    /**
     * Called once [driveLink] is saved or its failure is reported. The system can stop this
     * worker, and WorkManager then runs it again from the start, so a worker whose [getDriveLinks]
     * can change leaves out here the files that are already handled.
     */
    protected open suspend fun onFileHandled(driveLink: DriveLink.File) {
        // Every run exports all the files from getDriveLinks by default
    }

    abstract suspend fun exportFileUri(uri: Uri, driveLink: DriveLink.File): kotlin.Result<Unit>

    abstract suspend fun handleResult(result: Result)

    private companion object {
        /**
         * One lock per work. WorkManager can run a stopped export again while the stopped run is still
         * saving a file or removing it from the files left, so a run starts only once the previous run
         * of the same work has ended. Other exports do not wait. A later run of the same work can
         * still need the lock, so it is kept until the process ends.
         */
        val runLocks = ConcurrentHashMap<UUID, Mutex>()
    }
}
