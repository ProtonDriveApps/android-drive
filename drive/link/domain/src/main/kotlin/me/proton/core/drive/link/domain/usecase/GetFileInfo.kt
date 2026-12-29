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
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FileInfo
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

/**
 * Flag off, the mime type and active revision come from the link in the database (`GetLink`); flag on, from the
 * SDK node on the server. Null when the file is missing: flag off, `GetLink` fails with `NOT_EXISTS` (which also
 * covers a missing share or volume behind it); flag on, the SDK has no such node.
 */
class GetFileInfo @Inject constructor(
    private val getFileInfoLegacy: GetFileInfoLegacy,
    private val getFileInfoSdk: GetFileInfoSdk,
    private val getFeatureFlag: GetFeatureFlag,
    private val getShare: GetShare,
) {
    suspend operator fun invoke(fileId: FileId): Result<FileInfo?> =
        if (getFeatureFlag(driveAndroidSDKGetNode(fileId.userId)).on) {
            coRunCatchingException {
                val share = getShare(fileId.shareId).toResult().getOrThrow()
                getFileInfoSdk(FileContext(fileId.userId, fileId.nodeUid(share.volumeId), share.volumeType))
                    .getOrThrow()
            }
        } else {
            getFileInfoLegacy(fileId)
        }
}
