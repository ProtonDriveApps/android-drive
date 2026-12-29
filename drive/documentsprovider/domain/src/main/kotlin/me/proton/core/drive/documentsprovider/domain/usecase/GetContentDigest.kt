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

package me.proton.core.drive.documentsprovider.domain.usecase

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.usecase.GetNodeContext
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKGetNode
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.userId
import javax.inject.Inject

class GetContentDigest @Inject constructor(
    private val getContentDigestLegacy: GetContentDigestLegacy,
    private val getContentDigestSdk: GetContentDigestSdk,
    private val getFeatureFlag: GetFeatureFlag,
    private val getNodeContext: GetNodeContext,
) {

    suspend operator fun invoke(
        fileId: FileId,
        fallbackToRecalculateFromFile: Boolean = false,
    ): Result<String> = if (getFeatureFlag(driveAndroidSDKGetNode(fileId.userId)).on) {
        coRunCatchingException {
            getContentDigestSdk(getNodeContext(fileId).getOrThrow(), fallbackToRecalculateFromFile).getOrThrow()
        }
    } else {
        getContentDigestLegacy(fileId, fallbackToRecalculateFromFile)
    }

    suspend operator fun invoke(
        driveLink: DriveLink.File,
        fallbackToRecalculateFromFile: Boolean = false,
    ): Result<String> = getContentDigestLegacy(driveLink, fallbackToRecalculateFromFile)
}
