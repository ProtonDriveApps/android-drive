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

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKPhotosCreateAlbum
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.AlbumId
import javax.inject.Inject

class CreateAlbum @Inject constructor(
    private val createAlbumLegacy: CreateAlbumLegacy,
    private val createAlbumSdk: CreateAlbumSdk,
    private val getFeatureFlag: GetFeatureFlag,
) {
    suspend operator fun invoke(
        userId: UserId,
        albumName: String,
        isLocked: Boolean,
    ): Result<AlbumId> = coRunCatchingException {
        if (getFeatureFlag(driveAndroidSDKPhotosCreateAlbum(userId)).on) {
            // The SDK has no locked albums; no caller asks for one
            createAlbumSdk(
                userId = userId,
                albumName = albumName,
            ).getOrThrow()
        } else {
            createAlbumLegacy(
                userId = userId,
                albumName = albumName,
                isLocked = isLocked,
            ).getOrThrow()
        }
    }
}
