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

package me.proton.core.drive.pending.upload.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.pending.upload.data.db.entity.PendingUploadEntity
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload

@Dao
interface PendingUploadDao {

    @Insert
    suspend fun insert(entity: PendingUploadEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(entity: PendingUploadEntity): Long

    @Query("SELECT * FROM PendingUploadEntity WHERE user_id = :userId AND id = :id")
    suspend fun get(userId: UserId, id: String): PendingUploadEntity?

    @Query("SELECT * FROM PendingUploadEntity WHERE user_id = :userId AND id IN (:ids)")
    suspend fun getAll(userId: UserId, ids: List<String>): List<PendingUploadEntity>

    @Query("SELECT * FROM PendingUploadEntity WHERE user_id = :userId AND is_complete = 1 ORDER BY created_at, id")
    fun getAllCompleteFlow(userId: UserId): Flow<List<PendingUploadEntity>>

    @Query("SELECT * FROM PendingUploadEntity WHERE user_id = :userId")
    suspend fun getAll(userId: UserId): List<PendingUploadEntity>

    @Query("UPDATE PendingUploadEntity SET is_complete = 1, size = :size WHERE user_id = :userId AND id = :id")
    suspend fun complete(
        userId: UserId,
        id: String,
        size: Long,
    )

    @Query("DELETE FROM PendingUploadEntity WHERE user_id = :userId AND id IN (:ids)")
    suspend fun delete(userId: UserId, ids: List<String>)

    @Query(
        """
        UPDATE PendingUploadEntity
        SET destination_share_id = :shareId, destination_folder_id = :folderId, last_outcome = NULL, last_reason = NULL
        WHERE user_id = :userId AND id IN (:ids)
        """
    )
    suspend fun startUpload(
        userId: UserId,
        ids: List<String>,
        shareId: String,
        folderId: String,
    )

    @Query(
        """
        UPDATE PendingUploadEntity SET last_outcome = :outcome, last_reason = :reason
        WHERE user_id = :userId AND id IN (:ids)
        """
    )
    suspend fun setOutcome(
        userId: UserId,
        ids: List<String>,
        outcome: PendingUpload.Outcome,
        reason: Event.Upload.Reason?,
    )

    @Query("SELECT COUNT(*) FROM PendingUploadEntity WHERE user_id = :userId AND is_complete = 1")
    fun getCompleteCount(userId: UserId): Flow<Int>
}
