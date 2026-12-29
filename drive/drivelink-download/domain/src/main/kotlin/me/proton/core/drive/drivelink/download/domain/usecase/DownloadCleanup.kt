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
package me.proton.core.drive.drivelink.download.domain.usecase

import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.usecase.GetDownloadStagingTempFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.domain.manager.DownloadSdkManager
import me.proton.core.drive.file.base.domain.usecase.MoveToCache
import me.proton.core.drive.folder.domain.usecase.GetDescendants
import me.proton.core.drive.link.domain.entity.AlbumContext
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.decryptedFileName
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.revisionId
import me.proton.core.drive.linkdownload.domain.extension.downloadStateContext
import me.proton.core.drive.linkdownload.domain.usecase.RemoveDownloadState
import me.proton.core.drive.linkoffline.domain.usecase.IsLinkOrAnyAncestorMarkedAsOffline
import me.proton.core.drive.photo.domain.usecase.GetAllAlbumDirectChildren
import me.proton.core.drive.volume.domain.extension.volumeId
import java.io.File
import javax.inject.Inject

class DownloadCleanup @Inject constructor(
    private val isLinkOrAnyAncestorMarkedAsOffline: IsLinkOrAnyAncestorMarkedAsOffline,
    private val moveToCache: MoveToCache,
    private val removeDownloadState: RemoveDownloadState,
    private val getDescendants: GetDescendants,
    private val getAllAlbumDirectChildren: GetAllAlbumDirectChildren,
    private val getDownloadStagingTempFolder: GetDownloadStagingTempFolder,
    private val downloadSdkManager: DownloadSdkManager,
) {
    suspend operator fun invoke(nodeContext: NodeContext): Result<Unit> = coRunCatchingException {
        cleanup(nodeContext, includingDescendants = true)
    }

    private suspend fun cleanup(nodeContext: NodeContext, includingDescendants: Boolean) {
        if (isLinkOrAnyAncestorMarkedAsOffline(nodeContext.userId, nodeContext.nodeUid)) {
            return
        }
        when (nodeContext) {
            is RevisionContext -> fileCleanup(nodeContext)
            is FolderContext -> folderCleanup(nodeContext, includingDescendants)
            is AlbumContext -> albumCleanup(nodeContext, includingDescendants)
            is FileContext -> error(
                "Cleaning up a file needs a revision, got FileContext for ${nodeContext.nodeUid.linkId.logId()}"
            )
        }
    }

    private suspend fun fileCleanup(revisionContext: RevisionContext) = with(revisionContext) {
        downloadSdkManager.cancel(revisionUid)
        removeDownloadState(revisionContext)
        File(
            getDownloadStagingTempFolder(userId = userId, revisionUid = revisionUid),
            revisionUid.decryptedFileName,
        ).delete()
        moveToCache(userId, nodeUid.volumeId, revisionUid.revisionId)
    }

    private suspend fun folderCleanup(
        folderContext: FolderContext,
        includingDescendants: Boolean,
    ) {
        removeDownloadState(folderContext.downloadStateContext)
        if (includingDescendants) {
            getDescendants(
                folderContext = folderContext,
                refresh = false,
                includeProtonCloudFiles = false,
            )
                .getOrNull(LogTag.DOWNLOAD, "Failed to get descendants to clean up")
                ?.forEach { descendant ->
                    cleanup(descendant, includingDescendants = false)
                }
        }
    }

    private suspend fun albumCleanup(
        albumContext: AlbumContext,
        includingDescendants: Boolean,
    ) {
        removeDownloadState(albumContext.downloadStateContext)
        if (includingDescendants) {
            getAllAlbumDirectChildren(albumContext)
                .onSuccess { children ->
                    children.forEach { child ->
                        coRunCatchingException {
                            cleanup(child, includingDescendants = false)
                        }.getOrNull(LogTag.DOWNLOAD, "Failed to cleanup ${child.nodeUid.linkId.logId()}")
                    }
                }
        }
    }
}
