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

package me.proton.core.drive.files.data.operation.move.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.data.workmanager.addTags
import me.proton.core.drive.base.domain.api.ProtonApiCode
import me.proton.core.drive.base.domain.extension.onProtonHttpException
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedDriveLinks
import me.proton.core.drive.files.domain.operation.notification.MoveFileExtra
import me.proton.core.drive.files.domain.usecase.ChangeParent
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.Folder
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.link.domain.usecase.ParentExists
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.link.selection.domain.usecase.DeselectLinks
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.util.kotlin.CoreLogger
import java.util.Collections
import java.util.concurrent.TimeUnit
import me.proton.core.drive.i18n.R as I18N

@ExperimentalCoroutinesApi
@HiltWorker
class MoveFileWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val parentExists: ParentExists,
    private val broadcastMessages: BroadcastMessages,
    private val changeParent: ChangeParent,
    private val getSelectedDriveLinks: GetSelectedDriveLinks,
    private val deselectLinks: DeselectLinks,
    private val itemLifecycle: ItemLifecycle,
) : CoroutineWorker(appContext, params) {

    private val userId = UserId(requireNotNull(inputData.getString(KEY_USER_ID)))
    private val selectionId = SelectionId(requireNotNull(inputData.getString(KEY_SELECTION_ID)))
    private val shareId = ShareId(userId, requireNotNull(inputData.getString(KEY_MOVE_TO_SHARE_ID)))
    private val moveToParentId = getMoveToParentId()
    private val allowUndo = inputData.getBoolean(KEY_ALLOW_UNDO, true)

    override suspend fun doWork(): Result = supervisorScope {
        val driveLinks = getSelectedDriveLinks(selectionId).first()
        val parentExists = parentExists(moveToParentId).onFailure { error ->
            error.log(LogTag.MOVE, "Cannot get link to move file: $moveToParentId")
        }.onSuccess { exists ->
            if (!exists) CoreLogger.w(LogTag.MOVE, "Move target is missing or of another type: $moveToParentId")
        }.getOrDefault(false)
        if (driveLinks.isEmpty() || !parentExists) {
            broadcastMessages(
                userId = userId,
                message = applicationContext.getString(I18N.string.file_operation_error_occurred_moving_file),
                type = BroadcastMessage.Type.ERROR
            )
            driveLinks.forEach { driveLink -> driveLink.logFinished(ItemLifecycle.Outcome.FAILED) }
            deselectLinks(selectionId).onFailure { error ->
                error.log(LogTag.MOVE, "Failed to deselect links")
            }
            return@supervisorScope Result.failure()
        }
        val succeeded: MutableList<DriveLink> = Collections.synchronizedList(arrayListOf())
        val deferred = driveLinks.map { driveLink ->
            async {
                changeParent(driveLink.id, moveToParentId)
                    .onSuccess {
                        succeeded.add(driveLink)
                        driveLink.logFinished(ItemLifecycle.Outcome.SUCCEEDED)
                    }
                    .onFailure { error ->
                        driveLink.logFinished(ItemLifecycle.Outcome.FAILED)
                        if (!error.handledFileAlreadyExists()) {
                            error.log(LogTag.MOVE, "An error occurred while moving the file")
                            broadcastMessages(
                                userId = userId,
                                message = applicationContext.getString(I18N.string.file_operation_error_occurred_moving_file),
                                type = BroadcastMessage.Type.ERROR,
                                extra = MoveFileExtra(
                                    userId = userId,
                                    links = listOf(driveLink.parentId to driveLink.id),
                                    parentId = moveToParentId,
                                    allowUndo = allowUndo,
                                    exception = error,
                                )
                            )
                        }
                    }
            }
        }
        try {
            deferred.awaitAll()
            if (succeeded.isNotEmpty()) {
                broadcastMessages(
                    userId = userId,
                    message = succeeded.message,
                    extra = MoveFileExtra(
                        userId = userId,
                        links = succeeded.map { driveLink -> driveLink.parentId to driveLink.id },
                        parentId = moveToParentId,
                        allowUndo = allowUndo,
                    )
                )
            }
        } catch (e: CancellationException) {
            CoreLogger.d(LogTag.MOVE, e, e.message.orEmpty())
            cancel()
        }
        deselectLinks(selectionId).onFailure { error ->
            error.log(LogTag.MOVE, "Failed to deselect links")
        }
        return@supervisorScope Result.success()
    }

    private fun DriveLink.logFinished(outcome: ItemLifecycle.Outcome) =
        itemLifecycle.finished(ItemLifecycle.Flow.MOVE, id.id, outcome)

    private val List<DriveLink>.message: String get() = when (size) {
        1 -> applicationContext.getString(
            if (first() is Folder) {
                I18N.string.file_operation_moving_folder_successful
            } else {
                I18N.string.file_operation_moving_file_successful
            }
        )
        else -> applicationContext.resources.getQuantityString(
            I18N.plurals.file_operation_moving_multiple_successful,
            size,
            size,
        )
    }

    // TODO: Match on ProtonSdkError.Data.NodeNameConflict once the legacy move is removed
    private fun Throwable.handledFileAlreadyExists(): Boolean =
        onProtonHttpException { protonData ->
            if (protonData.code == ProtonApiCode.ALREADY_EXISTS) {
                broadcastMessages(
                    userId = userId,
                    message = applicationContext.getString(
                        I18N.string.file_operation_error_file_already_exists_at_destination
                    ),
                    type = BroadcastMessage.Type.ERROR,
                )
                true
            } else {
                false
            }
        } ?: false

    private fun getMoveToParentId(): ParentId =
        inputData.getString(KEY_MOVE_TO_FOLDER_ID)
            ?.let { folderId ->
                FolderId(shareId, folderId)
            }
            ?: inputData.getString(KEY_MOVE_TO_ALBUM_ID)
                ?.let { albumId ->
                    AlbumId(shareId, albumId)
                }
            ?: error("Parent not found")

    companion object {

        private const val KEY_USER_ID = "KEY_USER_ID"
        private const val KEY_SELECTION_ID = "KEY_SELECTION_ID"
        private const val KEY_MOVE_TO_FOLDER_ID = "KEY_MOVE_TO_FOLDER_ID"
        private const val KEY_MOVE_TO_ALBUM_ID = "KEY_MOVE_TO_ALBUM_ID"
        private const val KEY_MOVE_TO_SHARE_ID = "KEY_MOVE_TO_SHARE_ID"
        private const val KEY_ALLOW_UNDO = "KEY_ALLOW_UNDO"

        fun getWorkRequest(
            userId: UserId,
            selectionId: SelectionId,
            parentId: ParentId,
            allowUndo: Boolean,
            tags: Collection<String> = emptyList(),
        ): OneTimeWorkRequest = OneTimeWorkRequest.Builder(MoveFileWorker::class.java)
            .setInputData(
                Data.Builder()
                    .putString(KEY_USER_ID, userId.id)
                    .putString(KEY_SELECTION_ID, selectionId.id)
                    .apply {
                        putString(
                            when (parentId) {
                                is FolderId -> KEY_MOVE_TO_FOLDER_ID
                                is AlbumId -> KEY_MOVE_TO_ALBUM_ID
                            },
                            parentId.id,
                        )

                    }
                    .putString(KEY_MOVE_TO_SHARE_ID, parentId.shareId.id)
                    .putBoolean(KEY_ALLOW_UNDO, allowUndo)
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
