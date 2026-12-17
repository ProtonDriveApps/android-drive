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
package me.proton.core.drive.folder.domain.usecase

import kotlinx.coroutines.flow.flowOf
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.util.coRunCatching
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.extension.isProtonCloudFile
import me.proton.core.drive.link.domain.extension.linkId
import me.proton.core.drive.link.domain.extension.nodeContext
import me.proton.core.drive.link.domain.usecase.FindLinkIdsByNodeUid
import me.proton.core.drive.link.domain.usecase.GetLink
import me.proton.core.drive.volume.domain.extension.volumeId
import javax.inject.Inject

class GetDescendants @Inject constructor(
    private val getAllFolderChildren: GetAllFolderChildren,
    private val findLinkIdsByNodeUid: FindLinkIdsByNodeUid,
    private val getLink: GetLink,
) {
    suspend operator fun invoke(
        folderLink: Link.Folder,
        refresh: Boolean? = null,
    ): Result<List<Link>> = try {
        collectDescendants(folderLink, refresh)
    } catch (error: OutOfMemoryError) {
        // every descendant is held in one list, so an obscene count can exhaust the heap on its own
        System.gc()
        Result.failure(error)
    }

    private suspend fun collectDescendants(
        folderLink: Link.Folder,
        refresh: Boolean?,
    ): Result<List<Link>> = coRunCatchingException {
        val folders = mutableListOf(folderLink)
        val descendants = mutableListOf<Link>()
        while (folders.isNotEmpty()) {
            val parent = folders.removeAt(0)
            getAllFolderChildren(
                parent.id,
                refresh,
            )
                .getOrThrow()
                .let { links ->
                    links.forEach { link ->
                        if (link is Link.Folder) {
                            folders.add(link)
                        }
                    }
                    descendants.addAll(links)
                }
        }
        descendants
    }

    /** A context carries no mime type, so proton cloud files can only be dropped here. */
    suspend operator fun invoke(
        folderContext: FolderContext,
        refresh: Boolean? = null,
        includeProtonCloudFiles: Boolean = true,
    ): Result<List<NodeContext>> = coRunCatching {
        val volumeId = folderContext.nodeUid.volumeId
        invoke(folderContext.folderLink(), refresh)
            .getOrThrow()
            .filter { link -> includeProtonCloudFiles || !link.isProtonCloudFile }
            .map { link -> link.nodeContext(volumeId, folderContext.volumeType) }
    }

    /** Any share exposing the folder gives the same children, so the first cached one answers. */
    private suspend fun FolderContext.folderLink(): Link.Folder =
        findLinkIdsByNodeUid(userId, nodeUid)
            .getOrThrow()
            .filterIsInstance<FolderId>()
            .firstNotNullOfOrNull { folderId ->
                getLink(folderId, flowOf(false)).toResult().getOrNull(LogTag.FOLDER)
            }
            ?: error("No cached folder for ${nodeUid.linkId.logId()}")
}
