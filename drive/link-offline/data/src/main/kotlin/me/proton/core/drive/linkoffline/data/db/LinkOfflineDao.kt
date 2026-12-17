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
package me.proton.core.drive.linkoffline.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.data.db.LinkDao
import me.proton.drive.sdk.entity.NodeUid
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.volume.domain.extension.volumeId

@Dao
interface LinkOfflineDao : LinkDao {

    @Query(
        """
        SELECT EXISTS(SELECT * FROM LinkOfflineEntity
            WHERE user_id = :userId AND volume_id = :volumeId AND link_id = :linkId)
    """
    )
    suspend fun hasLinkOfflineEntity(userId: UserId, volumeId: String, linkId: String): Boolean

    @Query("""
        SELECT EXISTS (SELECT * FROM LinkOfflineEntity
            WHERE user_id = :userId AND volume_id = :volumeId AND link_id IN (:linkIds))
    """)
    suspend fun hasAnyLinkOfflineEntity(userId: UserId, volumeId: String, linkIds: List<String>): Boolean

    @Transaction
    @Query("""
        SELECT EXISTS (SELECT * FROM AlbumListingEntity
            LEFT JOIN ShareEntity ON
                AlbumListingEntity.user_id = ShareEntity.user_id AND
                AlbumListingEntity.share_id = ShareEntity.id
            LEFT JOIN LinkOfflineEntity ON
                AlbumListingEntity.user_id = LinkOfflineEntity.user_id AND
                ShareEntity.volume_id = LinkOfflineEntity.volume_id AND
                AlbumListingEntity.id = LinkOfflineEntity.link_id
            LEFT JOIN AlbumPhotoListingEntity ON
                AlbumListingEntity.user_id = AlbumPhotoListingEntity.user_id AND
                AlbumListingEntity.share_id = AlbumPhotoListingEntity.share_id AND
                AlbumListingEntity.id = AlbumPhotoListingEntity.album_id
            WHERE
                AlbumListingEntity.user_id = :userId AND
                ShareEntity.volume_id = :volumeId AND
                AlbumPhotoListingEntity.id = :fileId AND
                LinkOfflineEntity.link_id IS NOT NULL
        )
    """)
    suspend fun isPartOfAnOfflineAlbum(userId: UserId, volumeId: String, fileId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(vararg linkOfflineEntities: LinkOfflineEntity)

    @Query("""
        DELETE FROM LinkOfflineEntity
            WHERE user_id = :userId AND volume_id = :volumeId AND link_id = :linkId
    """)
    suspend fun delete(userId: UserId, volumeId: String, linkId: String)

    @Query("""
        DELETE FROM LinkOfflineEntity
            WHERE user_id = :userId AND volume_id = :volumeId AND link_id IN (:linkIds)
    """)
    suspend fun deleteOffline(userId: UserId, volumeId: String, linkIds: List<String>)

    suspend fun insertOrIgnore(userId: UserId, nodeUid: NodeUid) =
        insertOrIgnore(
            LinkOfflineEntity(
                userId = userId,
                volumeId = nodeUid.volumeId.id,
                linkId = nodeUid.linkId,
            )
        )

    @Transaction
    suspend fun hasAnyLinkOfflineEntity(userId: UserId, nodeUids: Set<NodeUid>): Boolean =
        nodeUids
            .groupBy { nodeUid -> nodeUid.volumeId }
            .any { (volumeId, uids) ->
                hasAnyLinkOfflineEntity(userId, volumeId.id, uids.map { uid -> uid.linkId })
            }

    companion object {
        const val LINK_JOIN_STATEMENT = """
            LEFT JOIN LinkOfflineEntity ON
                LinkEntity.user_id = LinkOfflineEntity.user_id AND
                ShareEntity.volume_id = LinkOfflineEntity.volume_id AND
                LinkEntity.id = LinkOfflineEntity.link_id
        """

        const val OFFLINE_CONDITION = """
            (LinkOfflineEntity.link_id IS NOT NULL)
        """
    }
}
