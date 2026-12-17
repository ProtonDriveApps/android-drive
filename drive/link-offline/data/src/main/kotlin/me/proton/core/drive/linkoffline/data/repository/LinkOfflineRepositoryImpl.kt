/*
 * Copyright (c) 2021-2023 Proton AG.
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
package me.proton.core.drive.linkoffline.data.repository

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.db.DatabaseLimits.MAX_VARIABLE_NUMBER
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.linkoffline.data.db.LinkOfflineDao
import me.proton.core.drive.linkoffline.domain.repository.LinkOfflineRepository
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

class LinkOfflineRepositoryImpl @Inject constructor(
    private val db: LinkOfflineDao,
) : LinkOfflineRepository {

    override suspend fun isMarkedOffline(userId: UserId, nodeUid: NodeUid): Boolean =
        db.hasLinkOfflineEntity(userId, nodeUid.volumeId.id, nodeUid.linkId)

    override suspend fun isAnyMarkedOffline(userId: UserId, nodeUids: Set<NodeUid>): Boolean =
        db.hasAnyLinkOfflineEntity(userId, nodeUids)

    override suspend fun addOffline(userId: UserId, nodeUid: NodeUid) =
        db.insertOrIgnore(userId, nodeUid)

    override suspend fun removeOffline(userId: UserId, nodeUid: NodeUid) =
        db.delete(userId, nodeUid.volumeId.id, nodeUid.linkId)

    override suspend fun removeOffline(userId: UserId, nodeUids: List<NodeUid>) = nodeUids
        .groupBy({ nodeUid -> nodeUid.volumeId.id }) { nodeUid -> nodeUid.linkId }
        .forEach { (volumeId, linkIds) ->
            linkIds.chunked(MAX_VARIABLE_NUMBER).forEach { chunk -> db.deleteOffline(userId, volumeId, chunk) }
        }

    override suspend fun isPartOfAnOfflineAlbum(userId: UserId, nodeUid: NodeUid): Boolean =
        db.isPartOfAnOfflineAlbum(userId, nodeUid.volumeId.id, nodeUid.linkId)
}
