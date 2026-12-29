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

package me.proton.core.drive.folder.create.domain.usecase

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.provider.ProtonDriveClientProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.eventmanager.base.domain.usecase.UpdateEventAction
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.domain.usecase.ValidateLinkName
import me.proton.core.drive.share.domain.usecase.GetShare
import me.proton.drive.sdk.entity.FolderNode
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject

class CreateFolder @Inject constructor(
    private val protonDriveClientProvider: ProtonDriveClientProvider,
    private val validateLinkName: ValidateLinkName,
    private val updateEventAction: UpdateEventAction,
    private val getShare: GetShare,
) {
    suspend operator fun invoke(
        parentFolderId: FolderId,
        folderName: String,
        shouldUpdateEvent: Boolean = true,
    ): Result<Pair<String, FolderId>> = coRunCatchingException {
        val share = getShare(parentFolderId.shareId).toResult().getOrThrow()
        val validatedName = validateLinkName(folderName).getOrThrow()
        val parentFolderUid = parentFolderId.nodeUid(share.volumeId)
        val block: suspend () -> FolderNode = {
            protonDriveClientProvider
                .getOrCreate(parentFolderId.userId)
                .getOrThrow()
                .createFolder(
                    parentFolderUid = parentFolderUid,
                    name = validatedName,
                    lastModificationTime = Instant.now().atOffset(ZoneOffset.UTC),
                )
        }
        val folderNode = if (shouldUpdateEvent) {
            updateEventAction(
                userId = parentFolderId.userId,
                nodeUid = parentFolderUid,
            ) {
                block.invoke()
            }
        } else {
            block.invoke()
        }
        validatedName to folderNode.linkId(parentFolderId.shareId)
    }
}
