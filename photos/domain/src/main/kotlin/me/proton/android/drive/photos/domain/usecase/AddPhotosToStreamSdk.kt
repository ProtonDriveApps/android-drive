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

import me.proton.core.drive.base.domain.api.ProtonApiCode
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult.AddRemovePhotoResult
import me.proton.core.drive.photo.domain.usecase.SavePhotosToTimelineSdk
import me.proton.core.drive.share.domain.usecase.GetShare
import me.proton.drive.sdk.entity.NodeResultPair
import javax.inject.Inject

class AddPhotosToStreamSdk @Inject constructor(
    private val findDuplicatesInStream: FindDuplicatesInStream,
    private val savePhotosToTimelineSdk: SavePhotosToTimelineSdk,
    private val getShare: GetShare,
    private val configurationProvider: ConfigurationProvider,
) {

    suspend operator fun invoke(
        albumId: AlbumId,
        photoIds: List<FileId>,
    ): Result<AddToRemoveFromAlbumResult> = coRunCatchingException {
        if (photoIds.isEmpty()) return@coRunCatchingException AddToRemoveFromAlbumResult()
        val limit = configurationProvider.savePhotoToStreamLimit
        check(photoIds.count() < limit) { "Cannot save more than $limit photos" }
        val duplicateIds = findDuplicatesInStream(albumId, photoIds).getOrThrow()
        val volumeIds = photoIds.map { photoId -> photoId.shareId }.distinct().associateWith { shareId ->
            getShare(shareId).toResult().getOrThrow().volumeId
        }
        val photoUids = photoIds.associateWith { photoId -> photoId.nodeUid(volumeIds.getValue(photoId.shareId)) }
        val uidsToSave = photoIds.filterNot { photoId -> photoId in duplicateIds }.map(photoUids::getValue)
        val resultPairs = if (uidsToSave.isEmpty()) {
            emptyMap()
        } else {
            savePhotosToTimelineSdk(albumId.userId, uidsToSave).associateBy { pair -> pair.nodeUid }
        }
        AddToRemoveFromAlbumResult(
            results = photoIds.map { photoId ->
                if (photoId in duplicateIds) {
                    AddRemovePhotoResult.Error(photoId.id, ProtonApiCode.ALREADY_EXISTS.toLong(), null)
                } else {
                    resultPairs[photoUids.getValue(photoId)].toAddRemovePhotoResult(photoId)
                }
            }
        )
    }

    private fun NodeResultPair?.toAddRemovePhotoResult(photoId: FileId): AddRemovePhotoResult = when (this) {
        is NodeResultPair.Success -> AddRemovePhotoResult.Success(photoId.id)
        is NodeResultPair.Failure -> AddRemovePhotoResult.Error(
            fileId = photoId.id,
            code = error.error?.primaryCode ?: 0L,
            error = error.message,
        )
        null -> AddRemovePhotoResult.Error(fileId = photoId.id, code = 0L, error = null)
    }
}
