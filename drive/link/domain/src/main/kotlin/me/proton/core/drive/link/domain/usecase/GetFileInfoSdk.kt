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

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FileInfo
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.drive.sdk.entity.AlbumNode
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.PhotoNode
import javax.inject.Inject

class GetFileInfoSdk @Inject constructor(
    private val fetchNode: FetchNode,
) {
    suspend operator fun invoke(fileContext: FileContext): Result<FileInfo?> = coRunCatchingException {
        val (mimeType, activeRevision) = when (val node = fetchNode(fileContext).getOrThrow()) {
            null -> return@coRunCatchingException null
            is FileNode -> node.mediaType to node.activeRevision
            is PhotoNode -> node.mediaType to node.activeRevision
            is FolderNode, is AlbumNode -> error("Node is not a file")
        }
        FileInfo(
            mimeType = mimeType,
            revisionContext = RevisionContext(fileContext.userId, activeRevision.uid, fileContext.volumeType),
        )
    }
}
