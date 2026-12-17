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
package me.proton.core.drive.linkdownload.domain.repository

import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.arch.DataResult
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.linkdownload.domain.entity.DownloadState
import me.proton.drive.sdk.entity.NodeUid

interface LinkDownloadRepository {

    /**
     * Get reactive [DownloadState] for given [revisionContext]
     */
    fun getDownloadStateFlow(
        revisionContext: RevisionContext,
    ): Flow<DataResult<DownloadState?>>

    /**
     * Inserts or updates given [revisionContext] with the given [downloadState]
     */
    suspend fun insertOrUpdateDownloadState(
        revisionContext: RevisionContext,
        downloadState: DownloadState,
    )

    /**
     * Removes [DownloadState] for given [revisionContext]
     */
    suspend fun removeDownloadState(
        revisionContext: RevisionContext,
    )

    /**
     * Removes [DownloadState] of every revision of [nodeUids]
     */
    suspend fun removeDownloadStates(userId: UserId, nodeUids: List<NodeUid>)

    /**
     * Tells if all non-excluded ([excludeMimeTypes]) links within a given [folderUid] are downloaded
     */
    suspend fun areAllFilesDownloaded(
        userId: UserId,
        folderUid: NodeUid,
        excludeMimeTypes: Set<String> = emptySet(),
    ): Boolean

    /**
     * Tells if all photos (links) within a given album are downloaded
     */
    suspend fun areAllAlbumPhotosDownloaded(
        userId: UserId,
        albumUid: NodeUid,
    ): Boolean

    fun getDownloadingCountFlow(userId: UserId): Flow<Long>

    suspend fun hasSignatureVerificationFailed(userId: UserId, nodeUid: NodeUid): Boolean

    suspend fun setSignatureVerificationFailed(userId: UserId, nodeUid: NodeUid)

    suspend fun removeSignatureVerificationFailed(userId: UserId, nodeUid: NodeUid)

    suspend fun removeSignatureVerificationFailed(userId: UserId, nodeUids: List<NodeUid>)
}
