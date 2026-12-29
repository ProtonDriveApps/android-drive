/*
 * Copyright (c) 2023 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.ui.viewmodel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.android.drive.extension.log
import me.proton.android.drive.photos.domain.usecase.RemovePhotosFromAlbum
import me.proton.android.drive.photos.presentation.extension.processRemove
import me.proton.android.drive.ui.options.Option
import me.proton.android.drive.ui.options.filterAlbums
import me.proton.android.drive.ui.options.filterAll
import me.proton.android.drive.ui.options.filterPermissions
import me.proton.android.drive.ui.options.filterPhotoTag
import me.proton.android.drive.ui.options.filterShare
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.log.LogTag.VIEW_MODEL
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.documentsprovider.domain.usecase.ExportToDownload
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.lowestCommonPermissions
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedDriveLinks
import me.proton.core.drive.drivelink.selection.domain.usecase.GetSelectedTrashedDriveLinks
import me.proton.core.drive.drivelink.shared.domain.usecase.CanManageSharing
import me.proton.core.drive.files.presentation.entry.OptionEntry
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.extension.requireFolderId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.link.selection.domain.usecase.DeselectLinks
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.photo.domain.usecase.ScanPhotoForTags
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.trash.domain.usecase.RestoreFromTrash
import me.proton.core.drive.trash.domain.usecase.SendToTrash
import me.proton.core.drive.volume.domain.usecase.HasPhotoVolume
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

@HiltViewModel
class MultipleFileOrFolderOptionsViewModel @Inject constructor(
    @ApplicationScope private val applicationScope: CoroutineScope,
    savedStateHandle: SavedStateHandle,
    getSelectedDriveLinks: GetSelectedDriveLinks,
    getSelectedTrashedDriveLinks: GetSelectedTrashedDriveLinks,
    private val restoreFromTrash: RestoreFromTrash,
    @param:ApplicationContext private val appContext: Context,
    private val sendToTrash: SendToTrash,
    private val exportToDownload: ExportToDownload,
    private val deselectLinks: DeselectLinks,
    private val removePhotosFromAlbum: RemovePhotosFromAlbum,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider,
    private val hasPhotoVolume: HasPhotoVolume,
    private val scanPhotoForTags: ScanPhotoForTags,
    private val canManageSharing: CanManageSharing,
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {
    private val selectionId = SelectionId(requireNotNull(savedStateHandle[KEY_SELECTION_ID]))
    private val trashed: Boolean = savedStateHandle.get<Boolean>(KEY_TRASHED) ?: false

    /**
     * The selected items the screen shows: the trashed ones for a selection made in Trash, the
     * others otherwise. An item whose trash state changed elsewhere stays out of the options.
     */
    val selectedDriveLinks: Flow<List<DriveLink>> = if (trashed) {
        getSelectedTrashedDriveLinks(selectionId)
    } else {
        getSelectedDriveLinks(selectionId)
    }
    // Send -> ACTION_SEND_MULTIPLE (mime type aggregation) - we need to update sendfiledialog with multiple file download
    //   Mime type aggregation - all the same use that one, all same prefix use prefix/*  else use */*
    private val albumId: AlbumId? = savedStateHandle.get<String>(KEY_ALBUM_ID)?.let { albumId ->
        AlbumId(
            ShareId(userId, savedStateHandle.require(KEY_ALBUM_SHARE_ID)),
            albumId
        )
    }

    fun entries(
        driveLinks: List<DriveLink>,
        runAction: (suspend () -> Unit) -> Unit,
        navigateToMove: (SelectionId, parentId: FolderId?) -> Unit,
        navigateToAddToAlbumsOptions: (SelectionId) -> Unit,
        navigateToShareMultiplePhotosOptions: (SelectionId) -> Unit,
        navigateToDeleteFromTrash: (SelectionId) -> Unit,
        dismiss: () -> Unit,
    ): Flow<List<OptionEntry<Unit>>> = combine(
        hasPhotoVolume(userId),
        canManageAllSharing(driveLinks),
    ) { hasPhotoVolume, canManageSharing ->
        options
            .filterAll(driveLinks)
            .filterAlbums(hasPhotoVolume, albumId)
            .filterPhotoTag(configurationProvider.scanPhotoFileForTags)
            .filterShare(false, albumId)
            .filterPermissions(driveLinks.lowestCommonPermissions, canManageSharing)
            .filter { option -> option != Option.Trash || driveLinks.isAllOrNoneTrashed }
            .map { option ->
                when (option) {
                    is Option.Trash -> if (driveLinks.all { driveLink -> driveLink.isTrashed }) {
                        option.buildRestore(
                            runAction = runAction,
                            restoreFromTrash = {
                                applicationScope.launch { restoreFromTrash(driveLinks) }
                            },
                        )
                    } else {
                        option.build(
                            runAction = runAction,
                            moveToTrash = {
                                applicationScope.launch {
                                    sendToTrash(userId, driveLinks).onFailure { error ->
                                        error.log(
                                            VIEW_MODEL,
                                            "Failed to send to trash for ${driveLinks.map { it.id.id }}"
                                        )
                                    }
                                    deselectLinks(selectionId).onFailure { error ->
                                        error.log(VIEW_MODEL, "Failed to deselect links")
                                    }
                                }
                            },
                        )
                    }
                    is Option.DeletePermanently -> option.build(
                        runAction = runAction,
                        navigateToDeleteAll = {
                            navigateToDeleteFromTrash(selectionId)
                        },
                    )
                    is Option.Move -> option.build(
                        runAction = runAction,
                        navigateToMoveAll = {
                            navigateToMove(selectionId, driveLinks.first().requireFolderId())
                        }
                    )
                    is Option.TagPhotoFile -> option.build(
                        runAction = runAction,
                        tagPhotos = {
                            applicationScope.launch {
                                scanPhotoForTags(driveLinks)
                                deselectLinks(selectionId).onFailure { error ->
                                    error.log(VIEW_MODEL, "Failed to deselect links")
                                }
                            }
                        }
                    )
                    is Option.Download -> option.build(
                        runAction = runAction,
                        download = {
                            applicationScope.launch {
                                exportToDownload(
                                    driveLinks.filterIsInstance<DriveLink.File>().map { driveLink -> driveLink.id }
                                ).onFailure { error ->
                                    error.log(
                                        VIEW_MODEL,
                                        "Failed to export to download for ${driveLinks.map { it.id.id }}"
                                    )
                                }
                            }
                        }
                    )
                    is Option.AddToAlbums -> option.build(
                        runAction = runAction,
                        navigateToAddToAlbumsOptions = {
                            navigateToAddToAlbumsOptions(selectionId)
                        }
                    )
                    is Option.RemoveFromAlbum -> option.build(
                        runAction = runAction,
                        removeSelectedFromAlbum = {
                            applicationScope.launch {
                                removePhotosFromAlbum(
                                    driveLinks
                                        .filterIsInstance<DriveLink.File>()
                                )
                                deselectLinks(selectionId).onFailure { error ->
                                    error.log(VIEW_MODEL, "Failed to deselect links")
                                }
                            }
                        },
                    )
                    is Option.ShareMultiplePhotos -> option.build(
                        runAction = runAction,
                        navigateToShareMultiplePhotosOptions = {
                            navigateToShareMultiplePhotosOptions(selectionId)
                        },
                    )
                    else -> throw IllegalStateException(
                        "Option ${option.javaClass.simpleName} is not found. Did you forget to add it?"
                    )
                }
            }
            .apply {
                if (isEmpty() || driveLinks.isEmpty()) dismiss()
            }
    }

    private val List<DriveLink>.isAllOrNoneTrashed: Boolean get() =
        all { driveLink -> driveLink.isTrashed } || none { driveLink -> driveLink.isTrashed }

    private suspend fun restoreFromTrash(driveLinks: List<DriveLink>) {
        if (driveLinks.size > configurationProvider.trashBatchSize) {
            broadcastMessages(
                userId = userId,
                message = appContext.getString(I18N.string.trash_many_items_take_a_while),
                type = BroadcastMessage.Type.INFO,
            )
        }
        driveLinks.groupBy { driveLink -> driveLink.volumeId }.forEach { (volumeId, volumeDriveLinks) ->
            coRunCatchingException {
                restoreFromTrash(userId, volumeId, volumeDriveLinks.map { driveLink -> driveLink.id })
            }.onFailure { error ->
                error.log(VIEW_MODEL, "Failed to restore ${volumeDriveLinks.size} items from trash")
            }
        }
        deselectLinks(selectionId).onFailure { error ->
            error.log(VIEW_MODEL, "Failed to deselect links")
        }
    }

    private fun canManageAllSharing(driveLinks: List<DriveLink>): Flow<Boolean> =
        if (driveLinks.isEmpty()) {
            flowOf(false)
        } else {
            combine(
                driveLinks
                    .distinctBy { driveLink -> driveLink.volumeId to driveLink.sharePermissions }
                    .map { driveLink -> canManageSharing(driveLink.id) }
            ) { values ->
                values.all { canManage -> canManage }
            }
        }

    private suspend fun scanPhotoForTags(driveLinks: List<DriveLink>) {
        scanPhotoForTags(
            driveLinks.first().volumeId,
            driveLinks.map { it.link }.filterIsInstance<Link.File>()
        ).onFailure { error ->
            error.log(VIEW_MODEL, "Failed to scan ${driveLinks.size} photos for tags")
        }
    }

    private suspend fun removePhotosFromAlbum(
        driveLinks: List<DriveLink.File>,
    ) {
        removePhotosFromAlbum(
            albumId = requireNotNull(albumId),
            fileIds = driveLinks.map { driveLink -> driveLink.id },
        )
            .onFailure { error ->
                error.log(VIEW_MODEL, "Failed to remove file from album")
                broadcastMessages(
                    userId = userId,
                    message = error.getDefaultMessage(
                        appContext,
                        configurationProvider.useExceptionMessage,
                    ),
                    type = BroadcastMessage.Type.ERROR,
                )
            }
            .onSuccess { result ->
                result.processRemove(appContext) { message, type ->
                    broadcastMessages(
                        userId = userId,
                        message = message,
                        type = type,
                    )
                }
            }
    }

    companion object {
        const val KEY_SELECTION_ID = "selectionId"
        const val KEY_ALBUM_ID = "albumId"
        const val KEY_ALBUM_SHARE_ID = "albumShareId"
        const val KEY_TRASHED = "trashed"

        private val options = setOf(
            Option.TagPhotoFile,
            Option.RemoveFromAlbum,
            Option.AddToAlbums,
            Option.ShareMultiplePhotos,
            Option.Download,
            Option.Move,
            Option.Trash,
            Option.DeletePermanently,
        )
    }
}
