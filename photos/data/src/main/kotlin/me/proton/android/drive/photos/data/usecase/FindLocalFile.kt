/*
 * Copyright (c) 2024-2025 Proton AG.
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

package me.proton.android.drive.photos.data.usecase

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKGetNode
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.share.domain.usecase.GetShare
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class FindLocalFile @Inject constructor(
    private val findLocalFileLegacy: FindLocalFileLegacy,
    private val findLocalFileSdk: FindLocalFileSdk,
    private val getFeatureFlag: GetFeatureFlag,
    private val getShare: GetShare,
) {
    suspend operator fun invoke(
        volumeId: VolumeId,
        fileId: FileId,
    ): Result<String?> =
        if (getFeatureFlag(driveAndroidSDKGetNode(fileId.userId)).on) {
            coRunCatchingException {
                val share = getShare(fileId.shareId).toResult().getOrThrow()
                findLocalFileSdk(FileContext(fileId.userId, fileId.nodeUid(share.volumeId), share.volumeType))
                    .getOrThrow()
            }
        } else {
            findLocalFileLegacy(volumeId, fileId)
        }
}
