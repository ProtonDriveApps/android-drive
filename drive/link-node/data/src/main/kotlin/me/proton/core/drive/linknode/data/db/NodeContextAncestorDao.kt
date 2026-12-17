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
package me.proton.core.drive.linknode.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.data.db.LinkDao
import me.proton.core.drive.linknode.data.db.entity.NodeContextAncestor

@Dao
interface NodeContextAncestorDao : LinkDao {

    /** Every path to [linkId] in [volumeId], root first, one chain per share exposing the node. */
    @Transaction
    @Query(
        """
            WITH RECURSIVE ancestors(link_id, share_id, user_id, rank) AS (
                SELECT LinkEntity.id, LinkEntity.share_id, LinkEntity.user_id, 0
                    FROM LinkEntity INNER JOIN ShareEntity ON
                        LinkEntity.share_id = ShareEntity.id AND
                        LinkEntity.user_id = ShareEntity.user_id
                    WHERE LinkEntity.user_id = :userId AND
                        ShareEntity.volume_id = :volumeId AND
                        LinkEntity.id = :linkId
                UNION ALL SELECT parent_id, LinkEntity.share_id, LinkEntity.user_id, rank+1 FROM LinkEntity, ancestors
                WHERE
                    LinkEntity.id = ancestors.link_id AND
                    LinkEntity.share_id = ancestors.share_id AND
                    LinkEntity.user_id = ancestors.user_id
            )
            SELECT
                LinkEntity.id AS link_id,
                LinkEntity.type AS type,
                LinkEntity.parent_id AS parent_id,
                ShareEntity.volume_id AS volume_id,
                ShareEntity.volume_type AS volume_type
            FROM ancestors INNER JOIN LinkEntity ON
                ancestors.link_id = LinkEntity.id AND ancestors.share_id = LinkEntity.share_id AND
                ancestors.user_id = LinkEntity.user_id
            INNER JOIN ShareEntity ON
                LinkEntity.share_id = ShareEntity.id AND LinkEntity.user_id = ShareEntity.user_id
            ORDER BY ancestors.share_id, rank DESC
        """
    )
    suspend fun getAncestors(
        userId: UserId,
        volumeId: String,
        linkId: String,
    ): List<NodeContextAncestor>
}
