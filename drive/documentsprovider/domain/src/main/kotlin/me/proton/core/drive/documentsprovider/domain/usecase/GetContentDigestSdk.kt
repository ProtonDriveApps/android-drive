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

package me.proton.core.drive.documentsprovider.domain.usecase

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.documentsprovider.domain.extension.activeRevisionUid
import me.proton.core.drive.documentsprovider.domain.extension.claimedSha1
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.usecase.FetchNode
import javax.inject.Inject

/** The claimed SHA1 of the file's active revision; a missing node fails even with the fallback. */
class GetContentDigestSdk @Inject constructor(
    private val fetchNode: FetchNode,
    private val getContentDigestFromFile: GetContentDigestFromFile,
) {
    suspend operator fun invoke(
        nodeContext: NodeContext,
        fallbackToRecalculateFromFile: Boolean = false,
    ): Result<String> = coRunCatchingException {
        // TODO: replace fetchNode with a cached GetNode once the SDK nodes are stored in the DB.
        val node = checkNotNull(fetchNode(nodeContext).getOrThrow()) { "Node not found" }
        node.claimedSha1
            ?: if (fallbackToRecalculateFromFile) {
                val revisionUid = checkNotNull(node.activeRevisionUid) { "Node has no file" }
                getContentDigestFromFile(
                    RevisionContext(nodeContext.userId, revisionUid, nodeContext.volumeType)
                ).getOrThrow()
            } else {
                error("File has no content digest")
            }
    }
}
