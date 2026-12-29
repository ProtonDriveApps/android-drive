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
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.extension.isProtonCloudMimeType
import me.proton.drive.sdk.entity.AlbumNode
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.PhotoNode
import javax.inject.Inject

class IsProtonCloudFileSdk @Inject constructor(
    private val fetchNode: FetchNode,
) {
    suspend operator fun invoke(nodeContext: NodeContext): Result<Boolean> = coRunCatchingException {
        // TODO: replace fetchNode with a cached GetNode once the SDK nodes are stored in the DB.
        when (val node = checkNotNull(fetchNode(nodeContext).getOrThrow()) { "Node not found" }) {
            is FileNode -> node.mediaType.isProtonCloudMimeType
            is PhotoNode -> node.mediaType.isProtonCloudMimeType
            is FolderNode, is AlbumNode -> false
        }
    }
}
