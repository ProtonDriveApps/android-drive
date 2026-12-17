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
import androidx.room.Query
import me.proton.core.data.room.db.BaseDao
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.linkdownload.data.db.entity.LinkDownloadFileSignatureVerificationFailedEntity

@Dao
abstract class LinkDownloadFileSignatureVerificationFailedDao : BaseDao<LinkDownloadFileSignatureVerificationFailedEntity>() {

    @Query("""
        SELECT EXISTS (
            SELECT * FROM LinkDownloadFileSignatureVerificationFailedEntity
            WHERE
                user_id = :userId AND
                volume_id = :volumeId AND
                link_id = :fileId
        )
    """)
    abstract suspend fun hasFileSignatureVerificationFailed(
        userId: UserId,
        volumeId: String,
        fileId: String,
    ): Boolean

    @Query("""
        DELETE FROM LinkDownloadFileSignatureVerificationFailedEntity
            WHERE user_id = :userId AND volume_id = :volumeId AND link_id = :fileId
    """)
    abstract suspend fun delete(userId: UserId, volumeId: String, fileId: String)

    @Query("""
        DELETE FROM LinkDownloadFileSignatureVerificationFailedEntity
            WHERE user_id = :userId AND volume_id = :volumeId AND link_id IN (:fileIds)
    """)
    abstract suspend fun delete(userId: UserId, volumeId: String, fileIds: List<String>)
}
