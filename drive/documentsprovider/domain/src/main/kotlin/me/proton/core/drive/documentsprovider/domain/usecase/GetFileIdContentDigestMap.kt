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

import me.proton.core.drive.drivelink.domain.usecase.GetNodeContext
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKGetNode
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.extension.userId
import javax.inject.Inject

class GetFileIdContentDigestMap @Inject constructor(
    private val getFileIdContentDigestMapLegacy: GetFileIdContentDigestMapLegacy,
    private val getFileIdContentDigestMapSdk: GetFileIdContentDigestMapSdk,
    private val getFeatureFlag: GetFeatureFlag,
    private val getNodeContext: GetNodeContext,
) {

    suspend operator fun invoke(
        fileIds: Set<FileId>,
    ): Map<FileId, String?> = fileIds.groupBy { fileId -> fileId.userId }
        .flatMap { (userId, userFileIds) ->
            if (getFeatureFlag(driveAndroidSDKGetNode(userId)).on) {
                val nodeContexts = getNodeContext(userFileIds).getOrThrow()
                val digests = getFileIdContentDigestMapSdk(nodeContexts.values.toSet())
                userFileIds.associateWith { fileId -> digests[nodeContexts.getValue(fileId)] }
            } else {
                getFileIdContentDigestMapLegacy(userFileIds.toSet())
            }.toList()
        }
        .toMap()
}
