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

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.photo.domain.entity.PhotoListingAnchor
import me.proton.core.drive.drivelink.photo.domain.repository.PhotoListingAnchorRepository
import me.proton.core.drive.link.domain.entity.PhotoTag
import me.proton.core.drive.photo.domain.repository.PhotoRepository
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class RefreshPhotoListings @Inject constructor(
    private val photoRepository: PhotoRepository,
    private val photoListingAnchorRepository: PhotoListingAnchorRepository,
) {

    suspend operator fun invoke(
        userId: UserId,
        volumeId: VolumeId,
        tag: PhotoTag?
    ): Result<Unit> = coRunCatchingException {
        photoRepository.deleteAll(userId, volumeId, tag)
        val key = tag?.let { PhotoListingAnchor.tagKey(it) } ?: PhotoListingAnchor.mainKey
        photoListingAnchorRepository.deleteAnchor(key, userId, volumeId)
    }
}
