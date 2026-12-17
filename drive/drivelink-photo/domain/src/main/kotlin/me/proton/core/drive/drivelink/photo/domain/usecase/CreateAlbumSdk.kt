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
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.provider.ProtonPhotosClientProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.usecase.ValidateLinkNameSize
import me.proton.core.drive.share.crypto.domain.usecase.GetPhotoShare
import javax.inject.Inject

class CreateAlbumSdk @Inject constructor(
    private val protonPhotosClientProvider: ProtonPhotosClientProvider,
    private val getPhotoShare: GetPhotoShare,
    private val updateEventAction: UpdateEventAction,
    private val validateLinkNameSize: ValidateLinkNameSize,
) {
    suspend operator fun invoke(userId: UserId, albumName: String): Result<AlbumId> = coRunCatchingException {
        val photoShare = getPhotoShare(userId).toResult().getOrThrow()
        val name = validateLinkNameSize(albumName).getOrThrow()
        updateEventAction(userId, photoShare.volumeId) {
            protonPhotosClientProvider.getOrCreate(userId).getOrThrow()
                .createAlbum(name)
                .linkId(photoShare.id)
        }
    }
}
