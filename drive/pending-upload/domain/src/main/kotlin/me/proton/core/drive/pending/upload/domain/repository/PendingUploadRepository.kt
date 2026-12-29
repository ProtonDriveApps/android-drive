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

package me.proton.core.drive.pending.upload.domain.repository

import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload

interface PendingUploadRepository {

    suspend fun insert(pendingUpload: PendingUpload)

    suspend fun insertOrIgnore(pendingUpload: PendingUpload): Boolean

    suspend fun getPendingUpload(userId: UserId, id: String): PendingUpload?

    suspend fun getPendingUploads(userId: UserId, ids: Collection<String>): List<PendingUpload>

    fun getCompletePendingUploads(userId: UserId): Flow<List<PendingUpload>>

    suspend fun getAllPendingUploads(userId: UserId): List<PendingUpload>

    suspend fun complete(
        userId: UserId,
        id: String,
        size: Bytes,
    )

    suspend fun delete(userId: UserId, ids: Collection<String>)

    suspend fun startUpload(
        userId: UserId,
        ids: Collection<String>,
        destination: FolderId,
    )

    suspend fun setOutcome(
        userId: UserId,
        ids: Collection<String>,
        outcome: PendingUpload.Outcome,
        reason: Event.Upload.Reason?,
    )

    fun getCompleteCount(userId: UserId): Flow<Int>

    suspend fun insertSavedFile(
        userId: UserId,
        id: String,
        fileId: FileId,
    )

    suspend fun getSavedFile(userId: UserId, id: String): FileId?

    suspend fun deleteSavedFiles(linkIds: Collection<LinkId>)
}
