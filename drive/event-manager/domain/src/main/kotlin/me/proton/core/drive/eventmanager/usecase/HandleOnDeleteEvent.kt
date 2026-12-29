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

package me.proton.core.drive.eventmanager.usecase

import kotlinx.coroutines.flow.first
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag.EVENTS
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.usecase.GetDriveLinks
import me.proton.core.drive.drivelink.download.domain.usecase.CancelDownload
import me.proton.core.drive.drivelink.download.domain.extension.downloadContext
import me.proton.core.drive.drivelink.offline.domain.usecase.DeleteLocalContent
import me.proton.core.drive.folder.domain.usecase.GetAllFolderChildren
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.extension.ids
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.domain.usecase.DeleteLinks
import me.proton.core.drive.linkdownload.domain.usecase.RemoveDownloadState
import me.proton.core.drive.linkdownload.domain.usecase.RemoveSignatureVerificationFailed
import me.proton.core.drive.linkoffline.domain.usecase.RemoveOffline
import me.proton.core.drive.linktrash.domain.usecase.RemoveTrashState
import me.proton.core.drive.pending.upload.domain.usecase.DeleteSavedFiles
import me.proton.core.drive.photo.domain.usecase.DeleteAlbumListings
import me.proton.core.drive.photo.domain.usecase.DeleteAlbumPhotoListings
import me.proton.core.drive.photo.domain.usecase.DeletePhotoListings
import me.proton.core.drive.photo.domain.usecase.DeleteRelatedPhotoLinks
import me.proton.core.drive.photo.domain.usecase.GetAllAlbumDirectChildren
import me.proton.core.drive.share.crypto.domain.usecase.DeleteLocalShares
import me.proton.core.drive.volume.crypto.domain.usecase.DeleteLocalVolumes
import javax.inject.Inject

@Suppress("LongParameterList")
class HandleOnDeleteEvent @Inject constructor(
    private val deleteLinks: DeleteLinks,
    private val getDriveLinks: GetDriveLinks,
    private val cancelDownload: CancelDownload,
    private val deleteLocalContent: DeleteLocalContent,
    private val getChildren: GetAllFolderChildren,
    private val deleteLocalShares: DeleteLocalShares,
    private val deletePhotoListings: DeletePhotoListings,
    private val deleteLocalVolumes: DeleteLocalVolumes,
    private val deleteAlbumListings: DeleteAlbumListings,
    private val deleteAlbumPhotoListings: DeleteAlbumPhotoListings,
    private val deleteRelatedPhotoLinks: DeleteRelatedPhotoLinks,
    private val getAllAlbumDirectChildren: GetAllAlbumDirectChildren,
    private val removeTrashState: RemoveTrashState,
    private val removeOffline: RemoveOffline,
    private val removeSignatureVerificationFailed: RemoveSignatureVerificationFailed,
    private val removeDownloadState: RemoveDownloadState,
    private val deleteSavedFiles: DeleteSavedFiles,
) {

    suspend operator fun invoke(linkIds: List<LinkId>, stopOnFailure: Boolean = false): Result<Unit> =
        coRunCatchingException {
            if (linkIds.isEmpty()) {
                return@coRunCatchingException
            }
            val driveLinks = getDriveLinks(linkIds).first()
            // The state tables lost their LinkEntity cascade, so their rows go explicitly.
            val nodeUidsByUser = driveLinks.groupBy(
                keySelector = { driveLink -> driveLink.id.userId },
                valueTransform = { driveLink -> driveLink.id.nodeUid(driveLink.volumeId) },
            )
            // Before the cancel: DownloadCleanup skips a node that is still marked offline.
            nodeUidsByUser.forEach { (userId, nodeUids) ->
                removeOffline(userId, nodeUids).logOrThrowIf(stopOnFailure)
            }
            driveLinks
                .forEach { driveLink ->
                    cancelDownload(driveLink.downloadContext)
                    when (driveLink) {
                        is DriveLink.File -> deleteLocalContent(driveLink)
                            .logOrThrowIf(stopOnFailure)
                        is DriveLink.Folder -> getChildren(driveLink.id, false)
                            .onSuccess { children ->
                                invoke(children.ids, stopOnFailure).logOrThrowIf(stopOnFailure)
                            }
                            .logOrThrowIf(stopOnFailure)
                        is DriveLink.Album -> getAllAlbumDirectChildren(driveLink.volumeId, driveLink.id)
                            .onSuccess { children ->
                                if (children.isNotEmpty()) {
                                    invoke(children, stopOnFailure).logOrThrowIf(stopOnFailure)
                                }
                            }
                            .logOrThrowIf(stopOnFailure)
                    }
                }
            // After the cancels: DownloadCleanup also skips a node under a folder still kept offline.
            nodeUidsByUser.forEach { (userId, nodeUids) ->
                removeDownloadState(userId, nodeUids).logOrThrowIf(stopOnFailure)
                removeSignatureVerificationFailed(userId, nodeUids).logOrThrowIf(stopOnFailure)
            }
            driveLinks
                .groupBy({ driveLink -> driveLink.volumeId }) { driveLink -> driveLink.id }
                .forEach { (volumeId, ids) ->
                    coRunCatchingException { removeTrashState(volumeId, ids) }.logOrThrowIf(stopOnFailure)
                }
            deleteSavedFiles(linkIds).logOrThrowIf(stopOnFailure)
            deleteLocalVolumes(linkIds).logOrThrowIf(stopOnFailure)
            deleteLocalShares(linkIds).logOrThrowIf(stopOnFailure)
            deleteLinks(linkIds).logOrThrowIf(stopOnFailure)
            deletePhotoListings(linkIds).logOrThrowIf(stopOnFailure)
            deleteAlbumPhotoListings(linkIds).logOrThrowIf(stopOnFailure)
            deleteAlbumListings(linkIds.filterIsInstance<AlbumId>()).logOrThrowIf(stopOnFailure)
            deleteRelatedPhotoLinks(linkIds.filterIsInstance<FileId>()).logOrThrowIf(stopOnFailure)
        }

    private fun Result<*>.logOrThrowIf(shouldThrow: Boolean) {
        if (shouldThrow) {
            getOrThrow()
        } else {
            getOrNull(EVENTS, "Error handling on delete event")
        }
    }
}
