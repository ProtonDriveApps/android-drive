/*
 * Copyright (c) 2022-2023 Proton AG.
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

package me.proton.core.drive.linkoffline.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.linknode.domain.entity.NodeContextNode
import me.proton.core.drive.linknode.domain.extension.ancestors
import me.proton.core.drive.linknode.domain.usecase.GetNodeContextNode
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

/** The node if marked, else the closest-to-root marked ancestor. First matching path wins. */
class GetFirstMarkedOfflineNode @Inject constructor(
    private val isMarkedAsOffline: IsMarkedAsOffline,
    private val getNodeContextNode: GetNodeContextNode,
) {
    suspend operator fun invoke(userId: UserId, nodeUid: NodeUid): NodeUid? {
        if (isMarkedAsOffline(userId, nodeUid)) return nodeUid
        return getNodeContextNode(userId, nodeUid)
            .getOrNull()
            .orEmpty()
            .firstNotNullOfOrNull { path -> path.firstMarkedFromRoot(userId) }
    }

    private suspend fun NodeContextNode.firstMarkedFromRoot(userId: UserId): NodeUid? =
        ancestors
            .map { ancestor -> ancestor.nodeContext.nodeUid }
            .toList()
            .asReversed()
            .firstOrNull { ancestorUid -> isMarkedAsOffline(userId, ancestorUid) }
}
