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
package me.proton.core.drive.linknode.data.repository

import me.proton.core.drive.link.data.api.entity.LinkDto
import me.proton.core.drive.link.domain.entity.AlbumContext
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.linknode.data.db.LinkAncestorDatabase
import me.proton.core.drive.linknode.data.db.entity.NodeContextAncestor
import me.proton.core.drive.linknode.domain.entity.NodeContextAncestry
import me.proton.core.drive.linknode.domain.repository.NodeContextNodeRepository
import me.proton.core.drive.volume.data.extension.toVolumeType
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.drive.sdk.entity.LegacyNodeUid
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

class NodeContextNodeRepositoryImpl @Inject constructor(
    private val db: LinkAncestorDatabase,
) : NodeContextNodeRepository {

    override suspend fun getAncestryPaths(
        userId: UserId,
        nodeUid: NodeUid,
    ): List<List<NodeContextAncestry>> =
        db.nodeContextAncestorDao
            .getAncestors(
                userId = userId,
                volumeId = nodeUid.volumeId.id,
                linkId = nodeUid.linkId,
            )
            .map { ancestor -> ancestor.toNodeContextAncestry(userId) }
            .splitIntoChains()

    /** A row whose parent is not the row before it starts a new chain. Needs no share. */
    private fun List<NodeContextAncestry>.splitIntoChains(): List<List<NodeContextAncestry>> =
        fold(mutableListOf<MutableList<NodeContextAncestry>>()) { chains, step ->
            val current = chains.lastOrNull()
            if (current != null && step.parentUid == current.last().nodeContext.nodeUid) {
                current += step
            } else {
                chains += mutableListOf(step)
            }
            chains
        }

    private fun NodeContextAncestor.toNodeContextAncestry(userId: UserId) = NodeContextAncestry(
        nodeContext = toNodeContext(userId),
        parentUid = parentId?.let { parentId ->
            LegacyNodeUid(volumeId = volumeId, linkId = parentId)
        },
    )

    private fun NodeContextAncestor.toNodeContext(userId: UserId): NodeContext {
        val nodeUid = LegacyNodeUid(volumeId = volumeId, linkId = this.linkId)
        val volume = volumeType.toVolumeType()
        return when (type) {
            LinkDto.TYPE_FILE -> FileContext(userId, nodeUid, volume)
            LinkDto.TYPE_FOLDER -> FolderContext(userId, nodeUid, volume)
            LinkDto.TYPE_ALBUM -> AlbumContext(userId, nodeUid, volume)
            else -> error("Unhandled link type: $type")
        }
    }
}
