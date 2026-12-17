/*
 * Copyright (c) 2025 Proton AG.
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

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKPhotosUpdateAlbum
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class UpdateAlbumCover @Inject constructor(
    private val updateAlbumCoverLegacy: UpdateAlbumCoverLegacy,
    private val updateAlbumCoverSdk: UpdateAlbumCoverSdk,
    private val getFeatureFlag: GetFeatureFlag,
) {

    suspend operator fun invoke(
        volumeId: VolumeId,
        albumId: AlbumId,
        newCoverFileId: FileId,
    ): Result<Unit> = coRunCatchingException {
        if (getFeatureFlag(driveAndroidSDKPhotosUpdateAlbum(albumId.userId)).on) {
            updateAlbumCoverSdk(
                volumeId = volumeId,
                albumId = albumId,
                newCoverFileId = newCoverFileId,
            ).getOrThrow()
        } else {
            updateAlbumCoverLegacy(
                volumeId = volumeId,
                albumId = albumId,
                newCoverFileId = newCoverFileId,
            ).getOrThrow()
        }
    }
}
