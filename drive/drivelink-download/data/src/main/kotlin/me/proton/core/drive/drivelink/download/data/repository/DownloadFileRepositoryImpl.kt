/*
 * Copyright (c) 2025 Proton AG.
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

package me.proton.core.drive.drivelink.download.data.repository

import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.function.pagedList
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.drivelink.download.data.db.DriveLinkDownloadDatabase
import me.proton.core.drive.drivelink.download.data.extension.toDownloadFileLink
import me.proton.core.drive.drivelink.download.data.extension.toFileDownloadEntity
import me.proton.core.drive.drivelink.download.domain.entity.DownloadFileLink
import me.proton.core.drive.drivelink.download.domain.entity.NetworkType
import me.proton.core.drive.drivelink.download.domain.repository.DownloadFileRepository
import me.proton.core.drive.drivelink.download.domain.entity.nodeUid
import me.proton.core.drive.drivelink.download.domain.entity.revisionUid
import me.proton.core.drive.drivelink.download.domain.entity.userId
import me.proton.core.drive.drivelink.download.domain.entity.volumeId
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.revisionId
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.core.drive.link.domain.entity.RevisionContext
import javax.inject.Inject

class DownloadFileRepositoryImpl @Inject constructor(
    private val db: DriveLinkDownloadDatabase,
    private val configurationProvider: ConfigurationProvider,
) : DownloadFileRepository {
    private val dao = db.fileDownloadDao

    override fun getCountFlow(userId: UserId): Flow<Int> =
        dao.getCountFlow(userId)

    override fun getCountFlow(userId: UserId, state: DownloadFileLink.State): Flow<Int> =
        dao.getCountFlow(userId, state)

    override suspend fun getNextIdleAndUpdate(
        userId: UserId,
        networkTypes: Set<NetworkType>,
        state: DownloadFileLink.State
    ): DownloadFileLink? = db.inTransaction {
        dao.getNext(userId, networkTypes, DownloadFileLink.State.IDLE)?.let { entity ->
            entity.copy(state = state).also {
                dao.update(it)
            }
        }?.toDownloadFileLink()
    }

    override suspend fun add(downloadFileLink: DownloadFileLink) {
        val volumeId = downloadFileLink.volumeId.id
        val linkId = downloadFileLink.nodeUid.linkId
        val revisionId = downloadFileLink.revisionUid.revisionId
        db.inTransaction {
            val entity = downloadFileLink.toFileDownloadEntity()
            dao.get(
                userId = downloadFileLink.userId,
                volumeId = volumeId,
                fileId = linkId,
                revisionId = revisionId,
            )?.let { existing ->
                dao.update(entity.copy(id = existing.id, state = existing.state))
            } ?: dao.insertOrIgnore(entity)
        }
    }

    override suspend fun delete(id: Long): Boolean =
        dao.delete(id) > 0

    override suspend fun delete(revisionContext: RevisionContext): Boolean =
        dao.delete(
            userId = revisionContext.userId,
            volumeId = revisionContext.nodeUid.volumeId.id,
            fileId = revisionContext.nodeUid.linkId,
            revisionId = revisionContext.revisionUid.revisionId,
        ) > 0

    override suspend fun deleteAll(userId: UserId) =
        dao.deleteAll(userId)

    override suspend fun resetAllState(userId: UserId, state: DownloadFileLink.State) =
        dao.resetAllState(userId, state)

    override suspend fun updateStateToFailed(id: Long, runAt: Long) = db.inTransaction {
        dao.get(id)?.let { entity ->
            dao.update(
                entity.copy(
                    state = DownloadFileLink.State.FAILED,
                    lastRunTimestamp = runAt,
                )
            )
        }
        Unit
    }

    override suspend fun getAllWithState(
        userId: UserId,
        state: DownloadFileLink.State
    ): List<DownloadFileLink> =
        pagedList(configurationProvider.dbPageSize) { fromIndex, count ->
            dao.getAll(userId, state, fromIndex, count).map { entity -> entity.toDownloadFileLink() }
        }

    override suspend fun resetStateAndIncreaseRetries(
        id: Long,
        state: DownloadFileLink.State,
    ) = db.inTransaction {
        dao.get(id)?.let { entity ->
            dao.update(
                entity.copy(
                    state = DownloadFileLink.State.IDLE,
                    numberOfRetries = entity.numberOfRetries + 1,
                )
            )
        }
        Unit
    }

}
