/*
 * Copyright (c) 2024 Proton AG.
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
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linknode.domain.extension.ancestorUids
import me.proton.core.drive.linknode.domain.usecase.GetNodeContextNode
import me.proton.core.drive.linkoffline.domain.repository.LinkOfflineRepository
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

class IsAnyAncestorMarkedAsOffline @Inject constructor(
    private val linkOfflineRepository: LinkOfflineRepository,
    private val getNodeContextNode: GetNodeContextNode,
) {

    suspend operator fun invoke(userId: UserId, nodeUid: NodeUid): Result<Boolean> = coRunCatchingException {
        // Across every share that exposes the node, not just one of them.
        val ancestorUids = getNodeContextNode(userId, nodeUid).getOrThrow().ancestorUids
        ancestorUids.isNotEmpty() &&
            linkOfflineRepository.isAnyMarkedOffline(userId, ancestorUids)
    }
}
