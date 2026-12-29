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

import me.proton.core.drive.base.domain.extension.findThrowable
import me.proton.core.drive.base.domain.provider.ProtonDriveClientProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkError
import me.proton.drive.sdk.entity.FolderNode
import javax.inject.Inject

/**
 * The folder that already holds the name when the Drive SDK fails to create a folder in
 * [parentFolderId] with a name conflict, or null when [error] is not such a conflict, names no
 * node, or names a node that is not a folder (a file with the same name also conflicts) or is
 * in the trash.
 */
class GetConflictingFolderId @Inject constructor(
    private val protonDriveClientProvider: ProtonDriveClientProvider
) {
    suspend operator fun invoke(parentFolderId: FolderId, error: Throwable): Result<FolderId?> =
        coRunCatchingException {
            val conflictingNodeUid = (
                error.findThrowable<ProtonDriveSdkException>()
                    ?.error
                    ?.additionalData as? ProtonSdkError.Data.NodeNameConflict
                )
                ?.conflictingNodeUid
                ?: return@coRunCatchingException null
            val node = protonDriveClientProvider
                .getOrCreate(parentFolderId.userId)
                .getOrThrow()
                .getNode(conflictingNodeUid)
            (node as? FolderNode)
                ?.takeIf { folderNode -> folderNode.trashTime == null }
                ?.linkId(parentFolderId.shareId)
        }
}
