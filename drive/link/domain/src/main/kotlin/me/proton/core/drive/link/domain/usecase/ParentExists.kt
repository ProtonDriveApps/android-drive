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

package me.proton.core.drive.link.domain.usecase

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidSDKGetNode
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlag
import me.proton.core.drive.link.domain.entity.ParentId
import me.proton.core.drive.link.domain.extension.nodeContext
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

/**
 * Flag off, a missing or wrong-type parent is a failure (`GetLink`).
 * Flag on, it is `false` and only share or SDK errors fail.
 */
class ParentExists @Inject constructor(
    private val parentExistsLegacy: ParentExistsLegacy,
    private val parentExistsSdk: ParentExistsSdk,
    private val getFeatureFlag: GetFeatureFlag,
    private val getShare: GetShare,
) {
    suspend operator fun invoke(parentId: ParentId): Result<Boolean> =
        if (getFeatureFlag(driveAndroidSDKGetNode(parentId.userId)).on) {
            coRunCatchingException {
                val share = getShare(parentId.shareId).toResult().getOrThrow()
                parentExistsSdk(parentId.nodeContext(share.volumeId, share.volumeType)).getOrThrow()
            }
        } else {
            parentExistsLegacy(parentId)
        }
}
