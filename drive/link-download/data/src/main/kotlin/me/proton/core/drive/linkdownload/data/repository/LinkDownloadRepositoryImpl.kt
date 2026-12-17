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
package me.proton.core.drive.linkdownload.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.proton.core.domain.arch.DataResult
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.db.DatabaseLimits.MAX_VARIABLE_NUMBER
import me.proton.core.drive.base.domain.extension.asSuccess
import me.proton.core.drive.base.domain.function.pagedList
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.revisionId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linkdownload.data.db.LinkDownloadDatabase
import me.proton.core.drive.linkdownload.data.db.entity.LinkDownloadFileSignatureVerificationFailedEntity
import me.proton.core.drive.linkdownload.data.db.entity.LinkDownloadState
import me.proton.core.drive.linkdownload.data.extension.toDownloadState
import me.proton.core.drive.linkdownload.domain.entity.DownloadState
import me.proton.core.drive.linkdownload.domain.repository.LinkDownloadRepository
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.RevisionUid

class LinkDownloadRepositoryImpl(
    private val db: LinkDownloadDatabase,
    private val configurationProvider: ConfigurationProvider,
) : LinkDownloadRepository {

    override fun getDownloadStateFlow(
        revisionContext: RevisionContext,
    ): Flow<DataResult<DownloadState?>> = db.linkDownloadDao.getDownloadStateFlow(
        userId = revisionContext.userId,
        volumeId = revisionContext.nodeUid.volumeId.id,
        linkId = revisionContext.nodeUid.linkId,
        revisionId = revisionContext.revisionUid.revisionId,
    ).map { entity ->
        entity?.toDownloadState().asSuccess
    }

    override suspend fun insertOrUpdateDownloadState(
        revisionContext: RevisionContext,
        downloadState: DownloadState,
    ) = db.linkDownloadDao.insertOrUpdate(
        userId = revisionContext.userId,
        volumeId = revisionContext.nodeUid.volumeId.id,
        linkId = revisionContext.nodeUid.linkId,
        revisionId = revisionContext.revisionUid.revisionId,
        downloadState = downloadState,
    )

    override suspend fun removeDownloadState(revisionContext: RevisionContext) =
        db.linkDownloadDao.delete(
            userId = revisionContext.userId,
            volumeId = revisionContext.nodeUid.volumeId.id,
            linkId = revisionContext.nodeUid.linkId,
            revisionId = revisionContext.revisionUid.revisionId,
        )

    override suspend fun removeDownloadStates(userId: UserId, nodeUids: List<NodeUid>) =
        nodeUids.forEachVolumeChunk { volumeId, linkIds ->
            db.linkDownloadDao.deleteAll(userId, volumeId, linkIds)
        }

    override suspend fun areAllFilesDownloaded(
        userId: UserId,
        folderUid: NodeUid,
        excludeMimeTypes: Set<String>,
    ): Boolean = pagedList(configurationProvider.dbPageSize) { fromIndex, count ->
        db.linkDownloadDao.getAllChildrenStates(
            userId = userId,
            volumeId = folderUid.volumeId.id,
            folderId = folderUid.linkId,
            excludeMimeTypes = excludeMimeTypes,
            limit = count,
            offset = fromIndex,
        )
    }.all { state -> state in downloadedStates }

    override suspend fun areAllAlbumPhotosDownloaded(
        userId: UserId,
        albumUid: NodeUid,
    ): Boolean = pagedList(configurationProvider.dbPageSize) { fromIndex, count ->
        db.linkDownloadDao.getAllAlbumChildrenStates(
            userId = userId,
            albumId = albumUid.linkId,
            limit = count,
            offset = fromIndex,
        )
    }.all { state -> state in downloadedStates }

    private val downloadedStates = listOf(LinkDownloadState.DOWNLOADED, LinkDownloadState.READY)

    override fun getDownloadingCountFlow(userId: UserId) = db.linkDownloadDao.getDownloadingCountFlow(userId)

    override suspend fun hasSignatureVerificationFailed(userId: UserId, nodeUid: NodeUid): Boolean =
        db.linkDownloadFileSignatureVerificationFailedDao.hasFileSignatureVerificationFailed(
            userId = userId,
            volumeId = nodeUid.volumeId.id,
            fileId = nodeUid.linkId,
        )

    override suspend fun removeSignatureVerificationFailed(userId: UserId, nodeUid: NodeUid) =
        db.linkDownloadFileSignatureVerificationFailedDao.delete(
            userId = userId,
            volumeId = nodeUid.volumeId.id,
            fileId = nodeUid.linkId,
        )

    override suspend fun removeSignatureVerificationFailed(userId: UserId, nodeUids: List<NodeUid>) =
        nodeUids.forEachVolumeChunk { volumeId, linkIds ->
            db.linkDownloadFileSignatureVerificationFailedDao.delete(userId, volumeId, linkIds)
        }

    private suspend fun List<NodeUid>.forEachVolumeChunk(block: suspend (String, List<String>) -> Unit) =
        groupBy({ nodeUid -> nodeUid.volumeId.id }) { nodeUid -> nodeUid.linkId }
            .forEach { (volumeId, linkIds) ->
                linkIds.chunked(MAX_VARIABLE_NUMBER).forEach { chunk -> block(volumeId, chunk) }
            }

    override suspend fun setSignatureVerificationFailed(userId: UserId, nodeUid: NodeUid) =
        db.linkDownloadFileSignatureVerificationFailedDao.insertOrIgnore(
            LinkDownloadFileSignatureVerificationFailedEntity(
                userId = userId,
                volumeId = nodeUid.volumeId.id,
                linkId = nodeUid.linkId,
            )
        )
}
