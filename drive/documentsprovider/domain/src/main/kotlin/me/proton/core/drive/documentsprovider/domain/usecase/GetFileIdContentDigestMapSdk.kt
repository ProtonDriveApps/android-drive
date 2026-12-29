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

import kotlinx.coroutines.flow.toList
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.documentsprovider.domain.extension.claimedSha1
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.provider.ProtonSdkClientProvider
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.drive.sdk.entity.LegacyNodeUid
import javax.inject.Inject

/** One `enumerateNodes` per volume; a deleted node or one without digest maps to null, any error fails the call. */
class GetFileIdContentDigestMapSdk @Inject constructor(
    private val protonSdkClientProvider: ProtonSdkClientProvider,
) {

    suspend operator fun invoke(
        nodeContexts: Set<NodeContext>,
    ): Map<NodeContext, String?> {
        val digests = nodeContexts.groupBy { nodeContext -> nodeContext.volumeKey }
            .flatMap { (volumeKey, volumeNodeContexts) -> getDigests(volumeKey, volumeNodeContexts).toList() }
            .toMap()
        return nodeContexts.associateWith { nodeContext -> digests[nodeContext] }
    }

    private suspend fun getDigests(
        volumeKey: VolumeKey,
        nodeContexts: List<NodeContext>,
    ): Map<NodeContext, String?> {
        val nodeContextsByNodeUid = nodeContexts.groupBy { nodeContext -> nodeContext.nodeUid.value }
        val nodeUids = nodeContexts.map { nodeContext -> nodeContext.nodeUid }.distinctBy { it.value }
        val client = protonSdkClientProvider.getOrCreate(volumeKey.userId, volumeKey.volumeType).getOrThrow()
        // An undecryptable node comes back degraded, without digest, so an error means the operation must not go on
        return client.enumerateNodes(nodeUids).toList().flatMap { node ->
            nodeContextsByNodeUid[node.uid.value].orEmpty().map { nodeContext -> nodeContext to node.claimedSha1 }
        }.toMap()
    }

    private val NodeContext.volumeKey: VolumeKey
        get() = VolumeKey(userId, LegacyNodeUid(nodeUid.value).volumeId, volumeType)

    private data class VolumeKey(val userId: UserId, val volumeId: String, val volumeType: Volume.Type)
}
