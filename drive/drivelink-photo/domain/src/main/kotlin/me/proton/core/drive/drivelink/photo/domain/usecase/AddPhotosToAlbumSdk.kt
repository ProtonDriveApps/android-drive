/*
 * Copyright (c) 2026 Proton AG.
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

package me.proton.core.drive.drivelink.photo.domain.usecase

import me.proton.core.drive.base.domain.provider.ProtonPhotosClientProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult
import me.proton.core.drive.photo.domain.extension.toAddToRemoveFromAlbumResult
import me.proton.core.drive.photo.domain.extension.toNodeResultPairs
import me.proton.core.drive.photo.domain.usecase.GetPhotoNodeUids
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class AddPhotosToAlbumSdk @Inject constructor(
    private val protonPhotosClientProvider: ProtonPhotosClientProvider,
    private val getPhotoNodeUids: GetPhotoNodeUids,
) {

    suspend operator fun invoke(
        volumeId: VolumeId,
        albumId: AlbumId,
        photoIds: List<FileId>,
    ): Result<AddToRemoveFromAlbumResult> = coRunCatchingException {
        if (photoIds.isEmpty()) {
            AddToRemoveFromAlbumResult()
        } else {
            // The SDK adds the related photos itself and copies photos from other volumes
            val photoIdsByUid = getPhotoNodeUids(photoIds).getOrThrow()
            val photoUids = photoIdsByUid.keys.toList()
            protonPhotosClientProvider.getOrCreate(albumId.userId).getOrThrow()
                .addPhotosToAlbum(albumId.nodeUid(volumeId), photoUids)
                .toNodeResultPairs(photoUids)
                .toAddToRemoveFromAlbumResult(photoIdsByUid)
        }
    }
}
