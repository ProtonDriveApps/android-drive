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
import me.proton.core.drive.base.domain.provider.ProtonPhotosClientProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult
import me.proton.core.drive.photo.domain.extension.toAddToRemoveFromAlbumResult
import me.proton.core.drive.photo.domain.extension.toNodeResultPairs
import me.proton.core.drive.photo.domain.usecase.GetPhotoNodeUids
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

class RemovePhotosFromAlbumSdk @Inject constructor(
    private val protonPhotosClientProvider: ProtonPhotosClientProvider,
    private val getPhotoNodeUids: GetPhotoNodeUids,
    private val getShare: GetShare,
    private val updateEventAction: UpdateEventAction,
) {

    suspend operator fun invoke(
        albumId: AlbumId,
        fileIds: List<FileId>,
    ): Result<AddToRemoveFromAlbumResult> = coRunCatchingException {
        if (fileIds.isEmpty()) {
            AddToRemoveFromAlbumResult()
        } else {
            val volumeId = getShare(albumId.shareId).toResult().getOrThrow().volumeId
            val photoIdsByUid = getPhotoNodeUids(fileIds).getOrThrow()
            val photoUids = photoIdsByUid.keys.toList()
            updateEventAction(
                userId = albumId.userId,
                volumeId = volumeId,
            ) {
                protonPhotosClientProvider.getOrCreate(albumId.userId).getOrThrow()
                    .removePhotosFromAlbum(albumId.nodeUid(volumeId), photoUids)
                    .toNodeResultPairs(photoUids)
            }.toAddToRemoveFromAlbumResult(photoIdsByUid)
        }
    }
}
