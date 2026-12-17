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
package me.proton.core.drive.linktrash.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.linknode.domain.extension.ancestorUids
import me.proton.core.drive.linknode.domain.usecase.GetNodeContextNode
import me.proton.core.drive.linktrash.domain.repository.LinkTrashRepository
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

class IsLinkOrAnyAncestorTrashed @Inject constructor(
    private val repository: LinkTrashRepository,
    private val getNodeContextNode: GetNodeContextNode,
) {
    suspend operator fun invoke(userId: UserId, nodeUid: NodeUid): Boolean {
        if (repository.isTrashed(userId, nodeUid)) return true
        // Across every share that exposes the node, not just one of them.
        val ancestorUids = getNodeContextNode(userId, nodeUid).getOrNull()?.ancestorUids
            ?: return false
        return ancestorUids.isNotEmpty() && repository.isAnyTrashed(userId, ancestorUids)
    }

}
