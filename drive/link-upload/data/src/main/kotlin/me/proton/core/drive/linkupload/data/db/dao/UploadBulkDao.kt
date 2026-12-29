/*
 * Copyright (c) 2022-2023 Proton AG.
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
package me.proton.core.drive.linkupload.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.linkupload.data.db.entity.UploadBulkEntity
import me.proton.core.drive.linkupload.data.db.entity.UploadBulkUriStringEntity
import me.proton.core.drive.linkupload.data.db.entity.UploadBulkWithUri

@Dao
interface UploadBulkDao {
    @Insert
    suspend fun insert(uploadBulkEntity: UploadBulkEntity): Long

    @Delete
    suspend fun delete(uploadBulkEntity: UploadBulkEntity)

    @Insert
    suspend fun insert(uploadBulkUriStringEntities: List<UploadBulkUriStringEntity>)

    @Query(
        """
            DELETE FROM UploadBulkUriStringEntity WHERE upload_bulk_id = :uploadBulkId AND uri IN(:uriStrings)
        """
    )
    suspend fun delete(uploadBulkId: Long, uriStrings: List<String>)

    @Query(
        """
            SELECT EXISTS(
                SELECT 1 FROM UploadBulkUriStringEntity WHERE permission_uri = :permissionUri
            )
        """
    )
    suspend fun hasPermissionUri(permissionUri: String): Boolean

    @Query(
        """
            DELETE FROM UploadBulkUriStringEntity WHERE uri IN(:uriStrings) AND upload_bulk_id IN (
                SELECT id FROM UploadBulkEntity WHERE user_id = :userId
            )
        """
    )
    suspend fun delete(userId: UserId, uriStrings: List<String>)

    @Query(
        """
            SELECT DISTINCT upload_bulk_id FROM UploadBulkUriStringEntity
            WHERE uri IN(:uriStrings) AND upload_bulk_id IN (SELECT id FROM UploadBulkEntity WHERE user_id = :userId)
        """
    )
    suspend fun getIds(userId: UserId, uriStrings: List<String>): List<Long>

    @Query(
        """
            DELETE FROM UploadBulkEntity WHERE id IN(:ids) AND NOT EXISTS (
                SELECT 1 FROM UploadBulkUriStringEntity WHERE upload_bulk_id = UploadBulkEntity.id
            )
        """
    )
    suspend fun deleteEmpty(ids: List<Long>)

    @Query("DELETE FROM UploadBulkEntity WHERE user_id = :userId")
    suspend fun deleteAll(userId: UserId)

    @Query("DELETE FROM UploadBulkEntity WHERE user_id = :userId AND parent_id = :parentId")
    suspend fun deleteAll(userId: UserId, parentId: String)

    @Transaction
    @Query("SELECT * FROM UploadBulkEntity WHERE user_id = :userId")
    suspend fun getAll(userId: UserId): List<UploadBulkWithUri>

    @Transaction
    @Query("SELECT * FROM UploadBulkEntity WHERE user_id = :userId AND parent_id = :parentId")
    suspend fun getAll(userId: UserId, parentId: String): List<UploadBulkWithUri>

    @Transaction
    @Query(
        """
        SELECT * FROM UploadBulkEntity WHERE id = :id
    """
    )
    suspend fun get(id: Long): UploadBulkWithUri?

    @Query(
        """
            SELECT UploadBulkUriStringEntity.uri FROM UploadBulkUriStringEntity
            INNER JOIN UploadBulkEntity ON UploadBulkEntity.id = UploadBulkUriStringEntity.upload_bulk_id
            WHERE UploadBulkEntity.user_id = :userId
        """
    )
    fun getUriStringsFlow(userId: UserId): Flow<List<String>>
}
