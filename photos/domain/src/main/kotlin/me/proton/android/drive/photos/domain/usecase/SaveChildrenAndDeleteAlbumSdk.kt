/*
 * Copyright (c) 2026 Proton AG.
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

package me.proton.android.drive.photos.domain.usecase

import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.crypto.domain.usecase.link.CreateMoveMultipleInfo
import me.proton.core.drive.documentsprovider.domain.usecase.GetFileIdContentDigestMap
import me.proton.core.drive.drivelink.domain.usecase.GetDriveLink
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.exception.LinksResultException
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.photo.domain.usecase.DeleteAlbum
import me.proton.core.drive.photo.domain.usecase.DeleteAlbumPhotoListings
import me.proton.core.drive.photo.domain.usecase.SavePhotosToTimelineSdk
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.entity.NodeResultPair
import javax.inject.Inject

class SaveChildrenAndDeleteAlbumSdk @Inject constructor(
    private val getPhotosDriveLink: GetPhotosDriveLink,
    private val deleteAlbum: DeleteAlbum,
    private val getFileIdContentDigestMap: GetFileIdContentDigestMap,
    private val findAndCheckDuplicates: FindAndCheckDuplicates,
    private val createMoveMultipleInfo: CreateMoveMultipleInfo,
    private val savePhotosToTimelineSdk: SavePhotosToTimelineSdk,
    private val updateEventAction: UpdateEventAction,
    private val deleteAlbumPhotoListings: DeleteAlbumPhotoListings,
    private val getDriveLink: GetDriveLink,
    private val saveChildrenAndDeleteAlbumLegacy: SaveChildrenAndDeleteAlbumLegacy,
) {
    suspend operator fun invoke(
        albumId: AlbumId,
        children: Set<FileId>,
    ): Result<Unit> = coRunCatchingException {
        val contentDigests = getFileIdContentDigestMap(children)
        // The SDK only reads the SHA1 from the extended attributes, legacy falls back to the server content hash
        val missingDigestCount = contentDigests.values.count { digest -> digest == null }
        if (missingDigestCount > 0) {
            CoreLogger.i(
                LogTag.ALBUM,
                "Save and delete album through legacy, $missingDigestCount of ${children.size} photos without digest",
            )
            return@coRunCatchingException saveChildrenAndDeleteAlbumLegacy(albumId, children).getOrThrow()
        }
        val album = getDriveLink(albumId).toResult().getOrThrow()
        val photosRoot = getPhotosDriveLink(albumId.userId).toResult().getOrThrow()
        val photosRootId = photosRoot.id

        // The SDK does not compare content hashes, so photos already in the timeline are left out here
        val moveMultipleInfo = createMoveMultipleInfo(
            newParentId = photosRootId,
            linksContentDigests = contentDigests,
        ).getOrThrow()
        val duplicateFileIds = findAndCheckDuplicates(photosRootId, moveMultipleInfo).getOrThrow()

        val photoUids = (children - duplicateFileIds).map { fileId -> fileId.nodeUid(album.volumeId) }
        if (photoUids.isNotEmpty()) {
            val results = updateEventAction(album.userId, photosRoot.volumeId) {
                savePhotosToTimelineSdk(album.userId, photoUids)
            }
            val failedCount = results.count { result -> result is NodeResultPair.Failure }
            if (failedCount > 0) {
                throw LinksResultException(failedCount, results.size - failedCount)
            }
        }
        deleteAlbumPhotoListings(
            userId = album.userId,
            volumeId = album.volumeId,
            albumId = album.id,
            fileIds = children,
        ).getOrNull(LogTag.ALBUM, "Failed to delete album photo listings")
        deleteAlbum(
            volumeId = photosRoot.volumeId,
            albumId = albumId,
            deleteAlbumPhotos = duplicateFileIds.isNotEmpty(),
        ).getOrThrow()
    }
}
