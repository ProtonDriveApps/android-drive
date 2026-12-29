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

package me.proton.core.drive.link.domain.usecase

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.extension.isNodeNotFound
import me.proton.core.drive.link.domain.provider.ProtonSdkClientProvider
import me.proton.drive.sdk.entity.Node
import javax.inject.Inject

/** Fetches the SDK node of [NodeContext] from the backend, without a cache; null when the node does not exist. */
class FetchNode @Inject constructor(
    private val protonSdkClientProvider: ProtonSdkClientProvider,
) {
    suspend operator fun invoke(nodeContext: NodeContext): Result<Node?> = coRunCatchingException {
        val nodeUid = nodeContext.nodeUid
        val client = protonSdkClientProvider.getOrCreate(nodeContext.userId, nodeContext.volumeType).getOrThrow()
        coRunCatchingException { client.getNode(nodeUid) }
            .onFailure { error -> if (!error.isNodeNotFound(nodeUid)) throw error }
            .getOrNull()
    }
}
