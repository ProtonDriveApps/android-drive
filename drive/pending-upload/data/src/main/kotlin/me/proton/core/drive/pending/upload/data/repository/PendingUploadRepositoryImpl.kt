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

package me.proton.core.drive.pending.upload.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.data.db.DatabaseLimits.MAX_VARIABLE_NUMBER
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.pending.upload.data.db.PendingUploadDatabase
import me.proton.core.drive.pending.upload.data.extension.toDocumentsProviderSavedFileEntity
import me.proton.core.drive.pending.upload.data.extension.toFileId
import me.proton.core.drive.pending.upload.data.extension.toPendingUpload
import me.proton.core.drive.pending.upload.data.extension.toPendingUploadEntity
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import javax.inject.Inject

class PendingUploadRepositoryImpl @Inject constructor(
    private val db: PendingUploadDatabase,
) : PendingUploadRepository {

    override suspend fun insert(pendingUpload: PendingUpload) =
        db.pendingUploadDao.insert(pendingUpload.toPendingUploadEntity())

    override suspend fun insertOrIgnore(pendingUpload: PendingUpload): Boolean =
        db.pendingUploadDao.insertOrIgnore(pendingUpload.toPendingUploadEntity()) != -1L

    override suspend fun getPendingUpload(userId: UserId, id: String): PendingUpload? =
        db.pendingUploadDao.get(userId, id)?.toPendingUpload()

    override suspend fun getPendingUploads(userId: UserId, ids: Collection<String>): List<PendingUpload> =
        ids.distinct().chunked(MAX_VARIABLE_NUMBER).flatMap { chunk ->
            db.pendingUploadDao.getAll(userId, chunk).map { entity -> entity.toPendingUpload() }
        }

    override fun getCompletePendingUploads(userId: UserId): Flow<List<PendingUpload>> =
        db.pendingUploadDao.getAllCompleteFlow(userId)
            .map { entities -> entities.map { entity -> entity.toPendingUpload() } }
            .distinctUntilChanged()

    override suspend fun getAllPendingUploads(userId: UserId): List<PendingUpload> =
        db.pendingUploadDao.getAll(userId).map { entity -> entity.toPendingUpload() }

    override suspend fun complete(
        userId: UserId,
        id: String,
        size: Bytes,
    ) = db.pendingUploadDao.complete(userId, id, size.value)

    override suspend fun delete(userId: UserId, ids: Collection<String>) = db.inTransaction {
        ids.chunked(MAX_VARIABLE_NUMBER).forEach { chunk -> db.pendingUploadDao.delete(userId, chunk) }
    }

    override suspend fun startUpload(
        userId: UserId,
        ids: Collection<String>,
        destination: FolderId,
    ) = db.inTransaction {
        ids.chunked(MAX_VARIABLE_NUMBER).forEach { chunk ->
            db.pendingUploadDao.startUpload(userId, chunk, destination.shareId.id, destination.id)
        }
    }

    override suspend fun setOutcome(
        userId: UserId,
        ids: Collection<String>,
        outcome: PendingUpload.Outcome,
        reason: Event.Upload.Reason?,
    ) = db.inTransaction {
        ids.chunked(MAX_VARIABLE_NUMBER).forEach { chunk ->
            db.pendingUploadDao.setOutcome(userId, chunk, outcome, reason)
        }
    }

    override fun getCompleteCount(userId: UserId): Flow<Int> =
        db.pendingUploadDao.getCompleteCount(userId).distinctUntilChanged()

    override suspend fun insertSavedFile(
        userId: UserId,
        id: String,
        fileId: FileId,
    ) = db.documentsProviderSavedFileDao.insertOrReplace(fileId.toDocumentsProviderSavedFileEntity(userId, id))

    override suspend fun getSavedFile(userId: UserId, id: String): FileId? =
        db.documentsProviderSavedFileDao.get(userId, id)?.toFileId()

    override suspend fun deleteSavedFiles(linkIds: Collection<LinkId>) = db.inTransaction {
        linkIds.groupBy({ linkId -> linkId.shareId }, { linkId -> linkId.id }).forEach { (shareId, ids) ->
            ids.distinct().chunked(MAX_VARIABLE_NUMBER).forEach { chunk ->
                db.documentsProviderSavedFileDao.delete(shareId.userId, shareId.id, chunk)
            }
        }
    }
}
