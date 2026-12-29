/*
 * Copyright (c) 2023 Proton AG.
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

package me.proton.core.drive.backup.domain.usecase

import me.proton.core.drive.backup.domain.entity.BackupFolder
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKPhotosDuplicities
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.share.domain.entity.Share
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

class FindDuplicates @Inject constructor(
    private val getFeatureFlag: GetFeatureFlag,
    private val getShare: GetShare,
    private val findDuplicatesSdk: FindDuplicatesSdk,
    private val findDuplicatesLegacy: FindDuplicatesLegacy,
) {
    suspend operator fun invoke(backupFolder: BackupFolder): Result<Unit> = coRunCatchingException {
        val folderId = backupFolder.folderId
        if (getFeatureFlag(driveAndroidSDKPhotosDuplicities(folderId.userId)).on && backupFolder.isInPhotoShare()) {
            findDuplicatesSdk(backupFolder).getOrThrow()
        } else {
            findDuplicatesLegacy(backupFolder).getOrThrow()
        }
    }

    private suspend fun BackupFolder.isInPhotoShare(): Boolean =
        getShare(folderId.shareId).toResult().getOrThrow().type == Share.Type.PHOTO
}
