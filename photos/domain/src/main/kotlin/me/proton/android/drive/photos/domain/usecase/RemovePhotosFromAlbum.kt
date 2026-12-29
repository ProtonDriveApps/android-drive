/*
 * Copyright (c) 2025 Proton AG.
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

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKPhotosRemoveFromAlbum
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult
import javax.inject.Inject

class RemovePhotosFromAlbum @Inject constructor(
    private val removePhotosFromAlbumLegacy: RemovePhotosFromAlbumLegacy,
    private val removePhotosFromAlbumSdk: RemovePhotosFromAlbumSdk,
    private val getFeatureFlag: GetFeatureFlag,
) {

    suspend operator fun invoke(
        albumId: AlbumId,
        fileIds: List<FileId>,
    ): Result<AddToRemoveFromAlbumResult> = coRunCatchingException {
        if (getFeatureFlag(driveAndroidSDKPhotosRemoveFromAlbum(albumId.userId)).on) {
            removePhotosFromAlbumSdk(albumId, fileIds).getOrThrow()
        } else {
            removePhotosFromAlbumLegacy(albumId, fileIds).getOrThrow()
        }
    }
}
