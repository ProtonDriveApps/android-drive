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
package me.proton.core.drive.linknode.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linknode.domain.entity.NodeContextAncestry
import me.proton.core.drive.linknode.domain.entity.NodeContextNode
import me.proton.core.drive.linknode.domain.repository.NodeContextNodeRepository
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

/** Every path to a node's ancestry. "Is any ancestor X" must look across all of them. */
class GetNodeContextNode @Inject constructor(
    private val repository: NodeContextNodeRepository,
) {
    suspend operator fun invoke(userId: UserId, nodeUid: NodeUid): Result<List<NodeContextNode>> =
        coRunCatchingException {
            repository.getAncestryPaths(userId, nodeUid)
                .mapNotNull { path ->
                    // A partially cached share yields a path that starts below its root. Drop that path
                    // only: failing the call would answer "no ancestor" for the healthy paths too.
                    runCatching { path.toNodeContextNode() }
                        .getOrNull(LogTag.DEFAULT, "Dropping incomplete ancestry path")
                }
        }

    /** Each path arrives root first, so a node's parent is already built when it is created. */
    private fun List<NodeContextAncestry>.toNodeContextNode(): NodeContextNode? {
        var current: NodeContextNode? = null
        forEach { ancestry ->
            require(ancestry.parentUid == current?.nodeContext?.nodeUid) {
                "Invalid ancestor, expected parent ${current?.nodeContext?.nodeUid?.value}"
            }
            val next = NodeContextNode(parent = current, nodeContext = ancestry.nodeContext)
            current?.child = next
            current = next
        }
        return current
    }
}
