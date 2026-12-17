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

package me.proton.core.drive.linkdownload.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.data.db.LinkDao
import me.proton.core.drive.linkdownload.data.db.entity.LinkDownloadState
import me.proton.core.drive.linkdownload.data.db.entity.LinkDownloadStateEntity
import me.proton.core.drive.linkdownload.domain.entity.DownloadState
import me.proton.core.drive.linktrash.data.db.dao.LinkTrashDao

@Dao
interface LinkDownloadDao : LinkDao {

    @Transaction
    @Query("""
        SELECT EXISTS(
            SELECT * FROM LinkDownloadStateEntity WHERE
                user_id = :userId AND volume_id = :volumeId AND link_id = :linkId AND revision_id = :revisionId
        )
    """)
    suspend fun hasLinkDownloadStateEntity(userId: UserId, volumeId: String, linkId: String, revisionId: String): Boolean

    @Update
    suspend fun update(vararg linkDownloadStateEntities: LinkDownloadStateEntity): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(vararg linkDownloadStateEntities: LinkDownloadStateEntity)

    @Transaction
    suspend fun insertOrUpdate(vararg linkDownloadStateEntities: LinkDownloadStateEntity) {
        update(*linkDownloadStateEntities)
        insertOrIgnore(*linkDownloadStateEntities)
    }

    @Delete
    suspend fun delete(vararg linkDownloadStateEntities: LinkDownloadStateEntity)

    @Query("""
        DELETE FROM LinkDownloadStateEntity WHERE
            user_id = :userId AND volume_id = :volumeId AND link_id = :linkId AND revision_id = :revisionId
    """)
    suspend fun delete(userId: UserId, volumeId: String, linkId: String, revisionId: String)

    @Query("""
        DELETE FROM LinkDownloadStateEntity WHERE user_id = :userId AND volume_id = :volumeId AND link_id IN (:linkIds)
    """)
    suspend fun deleteAll(userId: UserId, volumeId: String, linkIds: List<String>)

    @Query("""
        SELECT * FROM LinkDownloadStateEntity WHERE
            user_id = :userId AND volume_id = :volumeId AND link_id = :linkId AND revision_id = :revisionId
    """)
    fun getLinkDownloadStateFlow(userId: UserId, volumeId: String, linkId: String, revisionId: String): Flow<LinkDownloadStateEntity?>

    // We cannot use "SELECT * FROM" here because otherwise room throws an exception
    // java.lang.NullPointerException: Parameter specified as non-null is null: [...] parameter volumeId
    @Query("""
        SELECT * FROM LinkDownloadStateEntity
        WHERE
            LinkDownloadStateEntity.user_id = :userId AND
            LinkDownloadStateEntity.volume_id = :volumeId AND
            LinkDownloadStateEntity.link_id = :linkId AND
            LinkDownloadStateEntity.revision_id = :revisionId
    """)
    fun getDownloadStateFlow(
        userId: UserId,
        volumeId: String,
        linkId: String,
        revisionId: String,
    ): Flow<LinkDownloadStateEntity?>

    @Query("""
        SELECT COUNT(*) FROM LinkDownloadStateEntity
        WHERE
            LinkDownloadStateEntity.user_id = :userId AND
            (LinkDownloadStateEntity.state = 'DOWNLOADING' OR
            LinkDownloadStateEntity.state = 'DOWNLOADED')
    """)
    fun getDownloadingCountFlow(
        userId: UserId,
    ): Flow<Long>

    @Transaction
    @Query("""
        SELECT
            LinkDownloadStateEntity.state
        FROM
            LinkEntity
        JOIN ShareEntity ON
            LinkEntity.user_id = ShareEntity.user_id AND
            LinkEntity.share_id = ShareEntity.id
        LEFT JOIN LinkDownloadStateEntity ON
            LinkDownloadStateEntity.user_id = LinkEntity.user_id AND
            LinkDownloadStateEntity.volume_id = ShareEntity.volume_id AND
            LinkDownloadStateEntity.link_id = LinkEntity.id
       ${LinkTrashDao.LINK_JOIN_STATEMENT}
        WHERE
            LinkEntity.user_id = :userId AND
            ShareEntity.volume_id = :volumeId AND
            LinkEntity.parent_id = :folderId AND
            LinkEntity.mime_type NOT IN (:excludeMimeTypes) AND
            ${LinkTrashDao.NOT_TRASHED_CONDITION}
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getAllChildrenStates(
        userId: UserId,
        volumeId: String,
        folderId: String,
        excludeMimeTypes: Set<String>,
        limit: Int,
        offset: Int,
    ): List<LinkDownloadState?>

    @Transaction
    @Query("""
        SELECT
            LinkDownloadStateEntity.state
        FROM
            AlbumPhotoListingEntity
        INNER JOIN LinkEntity ON
            LinkEntity.user_id = AlbumPhotoListingEntity.user_id AND
            LinkEntity.share_id = AlbumPhotoListingEntity.share_id AND
            LinkEntity.id = AlbumPhotoListingEntity.id
        JOIN ShareEntity ON
            LinkEntity.user_id = ShareEntity.user_id AND
            LinkEntity.share_id = ShareEntity.id
        LEFT JOIN LinkFilePropertiesEntity ON
            LinkFilePropertiesEntity.file_user_id = LinkEntity.user_id AND
            LinkFilePropertiesEntity.file_share_id = LinkEntity.share_id AND
            LinkFilePropertiesEntity.file_link_id = LinkEntity.id
        LEFT JOIN LinkDownloadStateEntity ON
            LinkDownloadStateEntity.user_id = LinkEntity.user_id AND
            LinkDownloadStateEntity.volume_id = ShareEntity.volume_id AND
            LinkDownloadStateEntity.link_id = LinkEntity.id AND
            LinkDownloadStateEntity.revision_id = LinkFilePropertiesEntity.revision_id
        ${LinkTrashDao.LINK_JOIN_STATEMENT}
        WHERE
            AlbumPhotoListingEntity.user_id = :userId AND
            AlbumPhotoListingEntity.album_id = :albumId AND
            ${LinkTrashDao.NOT_TRASHED_CONDITION}
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getAllAlbumChildrenStates(
        userId: UserId,
        albumId: String,
        limit: Int,
        offset: Int,
    ): List<LinkDownloadState?>

    @Transaction
    suspend fun insertOrUpdate(
        userId: UserId,
        volumeId: String,
        linkId: String,
        revisionId: String,
        downloadState: DownloadState,
    ) {
        insertOrUpdate(
            LinkDownloadStateEntity(
                userId = userId,
                volumeId = volumeId,
                linkId = linkId,
                revisionId = revisionId,
                state = when (downloadState) {
                    is DownloadState.Downloading -> LinkDownloadState.DOWNLOADING
                    is DownloadState.Error -> LinkDownloadState.ERROR
                    is DownloadState.Downloaded -> LinkDownloadState.DOWNLOADED
                    is DownloadState.Ready -> LinkDownloadState.READY
                },
            )
        )
    }

    companion object {
        const val LINK_JOIN_STATEMENT = """
            LEFT JOIN  LinkDownloadStateEntity ON
                LinkEntity.user_id = LinkDownloadStateEntity.user_id AND
                ShareEntity.volume_id = LinkDownloadStateEntity.volume_id AND
                LinkEntity.id = LinkDownloadStateEntity.link_id AND
                (LinkFilePropertiesEntity.revision_id = LinkDownloadStateEntity.revision_id OR
                LinkFolderPropertiesEntity.folder_link_id IS NOT NULL OR
                LinkAlbumPropertiesEntity.album_link_id IS NOT NULL
                )
        """
    }
}
