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

package me.proton.core.drive.crypto.domain.usecase.file

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.usecase.ValidateLinkName
import me.proton.core.drive.share.domain.entity.Share
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

class GetFileName @Inject constructor(
    private val validateLinkName: ValidateLinkName,
    private val avoidDuplicateFileName: AvoidDuplicateFileName,
    private val getShare: GetShare,
) {
    suspend operator fun invoke(name: String, folderId: FolderId): Result<String> = coRunCatchingException {
        val validatedName = validateLinkName(name).getOrThrow()
        if (getShare(folderId.shareId).toResult().getOrThrow().type == Share.Type.PHOTO) {
            validatedName
        } else {
            avoidDuplicateFileName(
                fileName = validatedName,
                parentFolderId = folderId,
            ).getOrThrow()
        }
    }
}
