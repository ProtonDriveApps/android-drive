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
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.pending.upload.data.db.entity.DocumentsProviderSavedFileEntity

@Dao
interface DocumentsProviderSavedFileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplace(entity: DocumentsProviderSavedFileEntity)

    @Query("SELECT * FROM DocumentsProviderSavedFileEntity WHERE user_id = :userId AND pending_upload_id = :id")
    suspend fun get(userId: UserId, id: String): DocumentsProviderSavedFileEntity?

    @Query(
        "DELETE FROM DocumentsProviderSavedFileEntity " +
            "WHERE user_id = :userId AND share_id = :shareId AND link_id IN (:linkIds)"
    )
    suspend fun delete(
        userId: UserId,
        shareId: String,
        linkIds: List<String>,
    )
}
