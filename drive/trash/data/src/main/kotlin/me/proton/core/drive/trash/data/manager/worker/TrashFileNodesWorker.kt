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

package me.proton.core.drive.trash.data.manager.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import me.proton.core.domain.arch.DataResult
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.data.workmanager.addTags
import me.proton.core.drive.base.domain.api.ProtonApiCode.NOT_EXISTS
import me.proton.core.drive.base.domain.extension.onProtonHttpException
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.log.LogTag.TRASH
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.eventmanager.usecase.HandleOnDeleteEvent
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.extension.ids
import me.proton.core.drive.link.domain.repository.LinkRepository
import me.proton.core.drive.linktrash.domain.entity.TrashState
import me.proton.core.drive.linktrash.domain.repository.LinkTrashRepository
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.trash.data.manager.worker.WorkerKeys.KEY_USER_ID
import me.proton.core.drive.trash.data.manager.worker.WorkerKeys.KEY_VOLUME_ID
import me.proton.core.drive.trash.data.manager.worker.WorkerKeys.KEY_WORK_ID
import me.proton.core.drive.trash.domain.notification.TrashFilesExtra
import me.proton.core.drive.trash.domain.repository.DriveTrashRepository
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.drive.volume.domain.usecase.GetActiveVolumes
import java.util.concurrent.TimeUnit
import me.proton.core.drive.i18n.R as I18N

@HiltWorker
class TrashFileNodesWorker @AssistedInject constructor(
    private val driveTrashRepository: DriveTrashRepository,
    private val linkTrashRepository: LinkTrashRepository,
    private val broadcastMessages: BroadcastMessages,
    private val updateEventAction: UpdateEventAction,
    private val linkRepository: LinkRepository,
    private val handleOnDeleteEvent: HandleOnDeleteEvent,
    private val getActiveVolumes: GetActiveVolumes,
    itemLifecycle: ItemLifecycle,
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
) : AbstractMultiResponseCoroutineWorker(linkTrashRepository, itemLifecycle, appContext, params) {

    private val userId = UserId(inputData.getString(KEY_USER_ID) ?: "")
    private val volumeId = VolumeId(inputData.getString(KEY_VOLUME_ID) ?: "")
    override val workId = inputData.getString(KEY_WORK_ID) ?: ""
    override val lifecycleFlow = ItemLifecycle.Flow.TRASH

    override suspend fun executeCall(links: List<Link>): Map<LinkId, DataResult<Unit>> =
        updateEventAction(userId, volumeId) {
            driveTrashRepository.sendToTrash(userId, volumeId, links.ids)
        }

    override suspend fun handleSuccesses(linkIds: List<LinkId>) {
        val activeVolumes = getActiveVolumes(userId)
            .toResult()
            .onFailure { error ->
                error.log(
                    tag = TRASH,
                    message = "Failed getting active volumes",
                )
            }
            .getOrNull()
            ?.map { volume -> volume.id }
            ?: emptyList()
        linkTrashRepository.insertOrUpdateTrashState(volumeId, linkIds, TrashState.TRASHED)
        broadcastMessages(
            userId = userId,
            message = applicationContext.resources.getQuantityString(
                I18N.plurals.trash_operation_successful_format,
                linkIds.size,
                linkIds.size,
            ),
            type = BroadcastMessage.Type.SUCCESS,
            extra = TrashFilesExtra(
                userId = userId,
                volumeId = volumeId,
                links = linkIds,
                allowsUndo = volumeId in activeVolumes,
            )
        )
    }

    override suspend fun handleErrors(linkIds: List<LinkId>, exception: Exception?, message: String?) {
        exception?.log(TRASH, "Error while trashing ${linkIds.size} files")
        linkTrashRepository.removeTrashState(volumeId, linkIds)
        broadcastMessages(
            userId = userId,
            message = message ?: applicationContext.getString(I18N.string.trash_error_occurred_sending_to_trash),
            type = BroadcastMessage.Type.ERROR,
            extra = TrashFilesExtra(userId, volumeId, linkIds, exception ?: RuntimeException(message))
        )
        handleNotExists(linkIds)
    }

    private suspend fun handleNotExists(linkIds: List<LinkId>) {
        linkIds.forEach { linkId ->
            coRunCatchingException {
                linkRepository.fetchLink(linkId)
            }.onFailure { error ->
                error.log(TRASH, "Cannot get link ${linkId.id}")
                error.onProtonHttpException { protonData ->
                    if (protonData.code == NOT_EXISTS) {
                        handleOnDeleteEvent(listOf(linkId), stopOnFailure = true)
                            .onFailure { error ->
                                error.log(TRASH)
                            }
                    }
                }
            }
        }
    }

    companion object {

        fun getWorkRequest(
            userId: UserId,
            volumeId: VolumeId,
            workId: String,
            tags: List<String> = emptyList(),
        ): OneTimeWorkRequest = OneTimeWorkRequest.Builder(TrashFileNodesWorker::class.java)
            .setInputData(
                workDataOf(userId, volumeId, workId)
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTags(listOf(userId.id) + tags)
            .build()

        fun workDataOf(
            userId: UserId,
            volumeId: VolumeId,
            workId: String,
        ) = Data.Builder()
            .putString(KEY_USER_ID, userId.id)
            .putString(KEY_VOLUME_ID, volumeId.id)
            .putString(KEY_WORK_ID, workId)
            .build()
    }
}
