/*
 * Copyright (c) 2023-2024 Proton AG.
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

package me.proton.core.drive.backup.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import me.proton.core.data.room.db.BaseDao
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.backup.data.db.entity.BackupFileEntity
import me.proton.core.drive.backup.data.db.entity.BackupStateCount
import me.proton.core.drive.backup.data.db.entity.BackupStateCountEntity
import me.proton.core.drive.backup.domain.entity.BackupFileState
import me.proton.core.drive.base.data.db.Column

@Dao
abstract class BackupFileDao : BaseDao<BackupFileEntity>() {
    @Transaction
    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT BackupFileEntity.* FROM BackupFileEntity
            JOIN BackupFolderEntity ON BackupFolderEntity.bucket_id = BackupFileEntity.bucket_id
            WHERE BackupFolderEntity.user_id = :userId AND
            BackupFolderEntity.share_id = :shareId AND
            BackupFolderEntity.parent_id = :folderId AND
            BackupFileEntity.state = :state 
        )"""
    )
    abstract suspend fun getCountFlowByState(
        userId: UserId,
        shareId: String,
        folderId: String,
        state: BackupFileState,
    ): Int

    @Query("""
        SELECT * FROM BackupFileEntity
        WHERE
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            uri = :uriString
    """)
    abstract suspend fun get(
        userId: UserId,
        shareId: String,
        folderId: String,
        uriString: String,
    ): BackupFileEntity?

    @Query("""
        SELECT * FROM BackupFileEntity 
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId
            ORDER BY ${Column.CREATION_TIME} DESC LIMIT :limit OFFSET :offset
        """
    )
    abstract suspend fun getAll(
        userId: UserId,
        shareId: String,
        folderId: String,
        limit: Int,
        offset: Int,
    ): List<BackupFileEntity>

    @Query(
        """
        SELECT * FROM BackupFileEntity
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            bucket_id = :bucketId AND 
            state = :state
        ORDER BY ${Column.CREATION_TIME} DESC LIMIT :limit
        """
    )
    abstract suspend fun getAllInFolderWithState(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        state: BackupFileState,
        limit: Int,
    ): List<BackupFileEntity>

    @Transaction
    @Query(
        """
        SELECT BackupFileEntity.* FROM BackupFileEntity
        JOIN BackupFolderEntity ON BackupFileEntity.bucket_id = BackupFolderEntity.bucket_id
        WHERE BackupFolderEntity.user_id = :userId AND 
        BackupFolderEntity.share_id = :shareId AND 
        BackupFolderEntity.parent_id = :folderId AND 
        BackupFileEntity.state = :state
        ORDER BY ${Column.CREATION_TIME} DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun getAllInFolderIdWithState(
        userId: UserId,
        shareId: String,
        folderId: String,
        state: BackupFileState,
        limit: Int,
        offset: Int,
    ): Flow<List<BackupFileEntity>>

    @Query(
        """
        SELECT uri FROM BackupFileEntity WHERE
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            state = :state AND
            (:afterUriString IS NULL OR uri > :afterUriString)
        ORDER BY uri
        LIMIT :limit
        """
    )
    abstract suspend fun getUriStrings(
        userId: UserId,
        shareId: String,
        folderId: String,
        state: BackupFileState,
        afterUriString: String?,
        limit: Int,
    ): List<String>

    @Query(
        """
        SELECT * FROM BackupFileEntity 
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            bucket_id = :bucketId
        ORDER BY ${Column.CREATION_TIME} DESC LIMIT :limit OFFSET :offset"""
    )
    abstract suspend fun getAllInFolder(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        limit: Int,
        offset: Int,
    ): List<BackupFileEntity>

    @Transaction
    @Query(
        """
        SELECT 
            BackupFileEntity.*
        FROM 
            BackupFileEntity
        WHERE 
            BackupFileEntity.user_id = :userId AND  
            BackupFileEntity.share_id = :shareId AND
            BackupFileEntity.parent_id = :folderId AND
            BackupFileEntity.bucket_id = :bucketId AND
            BackupFileEntity.state == "READY" AND
            NOT $HAS_UPLOAD
        ORDER BY ${Column.CREATION_TIME} DESC
        LIMIT :limit
        OFFSET :offset"""
    )
    abstract suspend fun getAllInFolderToBackup(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        limit: Int,
        offset: Int,
    ): List<BackupFileEntity>

    @Query(
        """
        DELETE FROM BackupFileEntity 
        WHERE
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            uri = :uriString
        """
    )
    abstract suspend fun delete(
        userId: UserId,
        shareId: String,
        folderId: String,
        uriString: String,
    )


    @Transaction
    @Query(
        """
        SELECT 
            BackupFileEntity.state AS backupFileState, 
            $IS_UPLOAD_QUEUED AS isUploadQueued,
            COUNT(*) AS count
        FROM 
            BackupFileEntity
        WHERE 
            BackupFileEntity.user_id = :userId AND  
            BackupFileEntity.share_id = :shareId AND
            BackupFileEntity.parent_id = :folderId
        GROUP BY backupFileState, isUploadQueued
        ORDER BY backupFileState, isUploadQueued ASC
        """
    )
    abstract fun getProgression(
        userId: UserId,
        shareId: String,
        folderId: String,
    ): Flow<List<BackupStateCount>>

    @Transaction
    @Query(
        """
        SELECT 
            BackupFileEntity.state AS backupFileState, 
            $IS_UPLOAD_QUEUED AS isUploadQueued,
            COUNT(*) AS count
        FROM BackupFileEntity
        WHERE 
            BackupFileEntity.user_id = :userId AND  
            BackupFileEntity.share_id = :shareId AND
            BackupFileEntity.parent_id = :folderId AND
            BackupFileEntity.bucket_id = :bucketId
        GROUP BY backupFileState, isUploadQueued
        ORDER BY backupFileState, isUploadQueued ASC
        """
    )
    abstract fun getProgression(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
    ): Flow<List<BackupStateCount>>

    @Query(
        """
        UPDATE BackupFileEntity SET state = :state
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            uri = :uri
        """
    )
    abstract suspend fun updateState(
        userId: UserId,
        shareId: String,
        folderId: String,
        uri: String,
        state: BackupFileState,
    )

    @Query(
        """
        UPDATE BackupFileEntity SET state = :state
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            uri IN (:uriStrings)
        """
    )
    abstract suspend fun updateState(
        userId: UserId,
        shareId: String,
        folderId: String,
        uriStrings: List<String>,
        state: BackupFileState,
    )


    @Query(
        """
        UPDATE BackupFileEntity SET attempts = attempts + 1
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            uri = :uri
        """
    )
    abstract suspend fun incrementAttempts(
        userId: UserId,
        shareId: String,
        folderId: String,
        uri: String,
    )

    @Query(
        """
        UPDATE BackupFileEntity SET state = :state
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            bucket_id = :bucketId AND
            hash IN (:hashes)
        """
    )
    abstract suspend fun updateStateByHash(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        hashes: List<String>,
        state: BackupFileState,
    )

    @Query(
        """
        UPDATE BackupFileEntity SET state = :target, attempts = 0
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId
        """
    )
    abstract suspend fun updateStateInFolder(
        userId: UserId,
        shareId: String,
        folderId: String,
        target: BackupFileState,
    ): Int

    @Query(
        """
        UPDATE BackupFileEntity SET state = :target
        WHERE 
            user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId AND
            bucket_id = :bucketId AND 
            state = :source
        """
    )
    abstract suspend fun updateStateInFolder(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        source: BackupFileState,
        target: BackupFileState,
    ): Int

    @Query(
        """
        UPDATE BackupFileEntity SET state = :target
        WHERE 
            user_id = :userId AND 
            share_id = :shareId AND
            parent_id = :folderId AND
            bucket_id = :bucketId AND 
            state = :source AND
            attempts < :maxAttempts
        """
    )
    abstract suspend fun updateStateInFolder(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        source: BackupFileState,
        target: BackupFileState,
        maxAttempts: Long,
    ): Int

    @Query(
        """
        UPDATE BackupFileEntity SET attempts = 0
        WHERE user_id = :userId AND
            share_id = :shareId AND
            parent_id = :folderId
        """
    )
    abstract suspend fun resetFilesAttempts(
        userId: UserId,
        shareId: String,
        folderId: String,
    ): Int

    @Query(
        """
        DELETE FROM BackupFileEntity
        WHERE user_id = :userId AND 
            share_id = :shareId AND
            parent_id = :folderId AND
            bucket_id = :bucketId AND 
            state in (:state)
        """
    )
    abstract suspend fun deleteFromFolderWithState(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        vararg state: BackupFileState,
    )

    @Query(
        """
        DELETE FROM BackupFileEntity
        WHERE user_id = :userId AND 
            bucket_id IN (
                SELECT BackupFolderEntity.bucket_id FROM BackupFolderEntity
                WHERE BackupFolderEntity.user_id = :userId AND 
                BackupFolderEntity.share_id = :shareId AND 
                BackupFolderEntity.parent_id = :folderId
            ) AND 
            state in (:state)
        """
    )
    abstract suspend fun deleteForFolderIdWithState(
        userId: UserId,
        shareId: String,
        folderId: String,
        vararg state: BackupFileState,
    )

    @Query(
        """
        SELECT NOT EXISTS (SELECT * FROM BackupFileEntity 
            WHERE user_id = :userId AND 
                share_id = :shareId AND
                parent_id = :folderId AND
                bucket_id = :bucketId AND 
                state not in (:state)   )
        
        """
    )
    abstract suspend fun isAllFilesInState(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
        vararg state: BackupFileState,
    ): Boolean

    @Query(
        """
        SELECT EXISTS (SELECT * FROM BackupFileEntity
            WHERE user_id = :userId AND
                share_id = :shareId AND
                parent_id = :folderId AND
                bucket_id = :bucketId)
        """
    )
    abstract suspend fun hasFilesInFolder(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
    ): Boolean

    @Transaction
    @Query(
        """
        SELECT 
            BackupFileEntity.state AS backupFileState, 
            $UPLOAD_STATE AS uploadState, 
            COUNT(*) AS count
        FROM 
            BackupFileEntity
        WHERE 
            BackupFileEntity.user_id = :userId AND  
            BackupFileEntity.share_id = :shareId AND
            BackupFileEntity.parent_id = :folderId AND
            BackupFileEntity.bucket_id = :bucketId
        GROUP BY backupFileState, uploadState
        ORDER BY backupFileState, uploadState ASC
        """
    )
    abstract suspend fun getStatsForFolder(
        userId: UserId,
        shareId: String,
        folderId: String,
        bucketId: Int,
    ): List<BackupStateCountEntity>

    @Query(
        """
        UPDATE BackupFileEntity SET state = "FAILED"
        WHERE user_id = :userId AND state = "ENQUEUED"
        AND NOT $IS_UPLOAD_QUEUED
        """
    )
    abstract suspend fun markOrphanedEnqueuedFilesAsFailed(userId: UserId): Int

    private companion object {
        const val UPLOAD_MATCHES_FILE = """
            LinkUploadEntity.uri = BackupFileEntity.uri AND
            +LinkUploadEntity.user_id = BackupFileEntity.user_id AND
            +LinkUploadEntity.share_id = BackupFileEntity.share_id AND
            +LinkUploadEntity.parent_id = BackupFileEntity.parent_id
        """

        const val HAS_UPLOAD = """EXISTS (
            SELECT 1 FROM LinkUploadEntity WHERE $UPLOAD_MATCHES_FILE
        )"""

        const val UPLOAD_STATE = """(
            SELECT LinkUploadEntity.state FROM LinkUploadEntity
            WHERE $UPLOAD_MATCHES_FILE
            LIMIT 1
        )"""

        const val HAS_PENDING_BULK = """EXISTS (
            SELECT 1 FROM UploadBulkUriStringEntity
            JOIN UploadBulkEntity ON UploadBulkEntity.id = UploadBulkUriStringEntity.upload_bulk_id
            WHERE UploadBulkUriStringEntity.uri = BackupFileEntity.uri AND
                +UploadBulkEntity.user_id = BackupFileEntity.user_id AND
                +UploadBulkEntity.share_id = BackupFileEntity.share_id AND
                +UploadBulkEntity.parent_id = BackupFileEntity.parent_id
        )"""

        const val IS_UPLOAD_QUEUED = "($HAS_UPLOAD OR $HAS_PENDING_BULK)"
    }
}
