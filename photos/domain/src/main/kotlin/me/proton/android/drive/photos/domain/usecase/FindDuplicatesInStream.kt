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

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.crypto.domain.usecase.file.CreateCopyInfo
import me.proton.core.drive.documentsprovider.domain.usecase.GetContentDigest
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.rootFolderId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.photo.domain.usecase.GetRelatedPhotoIds
import me.proton.core.drive.share.crypto.domain.usecase.GetPhotoShare
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

/** Photos whose name and content are already in the user's timeline, found as [AddPhotosToFolder] does. */
class FindDuplicatesInStream @Inject constructor(
    private val getPhotoShare: GetPhotoShare,
    private val getShare: GetShare,
    private val getRelatedPhotoIds: GetRelatedPhotoIds,
    private val createCopyInfo: CreateCopyInfo,
    private val getContentDigest: GetContentDigest,
    private val findAndCheckDuplicates: FindAndCheckDuplicates,
) {

    suspend operator fun invoke(
        albumId: AlbumId,
        photoIds: List<FileId>,
    ): Result<Set<FileId>> = coRunCatchingException {
        val photoShare = getPhotoShare(albumId.userId).toResult().getOrThrow()
        val albumVolumeId = getShare(albumId.shareId).toResult().getOrThrow().volumeId
        val photoIdAndCopyInfosMap = photoIds.associateWith { photoId ->
            val relatedPhotoIds = getRelatedPhotoIds(albumVolumeId, albumId, photoId).getOrThrow()
            createCopyInfo(
                newVolumeId = photoShare.volumeId,
                newParentId = photoShare.rootFolderId,
                fileId = photoId,
                relatedPhotoIds = relatedPhotoIds,
                contentDigestMap = (listOf(photoId) + relatedPhotoIds).associateWith { id ->
                    getContentDigest(id).getOrNull()
                }
            ).getOrThrow()
        }
        findAndCheckDuplicates(
            newParentId = photoShare.rootFolderId,
            copyInfos = photoIdAndCopyInfosMap,
        ).getOrThrow()
    }
}
