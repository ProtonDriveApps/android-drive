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

package me.proton.core.drive.test.sdk

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkClient
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.NodeResultPair
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.RecentlyAccessedReportItem
import me.proton.drive.sdk.entity.RevisionThumbnail
import me.proton.drive.sdk.entity.RevisionUid
import me.proton.drive.sdk.entity.ThumbnailType
import java.time.Instant
import java.util.Collections

/** State-based [ProtonSdkClient] shared by the Drive and Photos fakes; override a member to inject a failure. */
open class TestProtonSdkClient : ProtonSdkClient {

    /** Keyed by the seeded uid; look a node up by any uid type of the same value with [findNode]. */
    val nodes: MutableMap<NodeUid, Node> = mutableMapOf()
    val thumbnails: MutableMap<Pair<RevisionUid, ThumbnailType>, ByteArray> = mutableMapOf()

    // Thumbnail batches run concurrently.
    val thumbnailRequests: MutableList<Pair<List<RevisionUid>, ThumbnailType>> =
        Collections.synchronizedList(mutableListOf())
    val leftNodeUids: MutableList<NodeUid> = mutableListOf()
    val reportedRecentlyAccessed: MutableList<RecentlyAccessedReportItem> = mutableListOf()
    var emptyTrashCount: Int = 0
        private set
    var closed: Boolean = false
        private set

    /** The time [trashNodes] stamps on the nodes it trashes; null (not seeded) stamps [Instant.EPOCH]. */
    var trashTime: Instant? = null

    override suspend fun getNode(nodeUid: NodeUid): Node? = findNode(nodeUid)

    override fun enumerateNodes(nodeUids: List<NodeUid>): Flow<Node> = flow {
        nodeUids.forEach { nodeUid -> findNode(nodeUid)?.let { node -> emit(node) } }
    }

    override fun enumerateThumbnails(revisionUids: List<RevisionUid>, type: ThumbnailType): Flow<RevisionThumbnail> = flow {
        thumbnailRequests += revisionUids to type
        revisionUids.forEach { revisionUid ->
            val thumbnail = thumbnails.entries
                .firstOrNull { (key, _) -> key.first.value == revisionUid.value && key.second == type }
                ?.value
            emit(
                RevisionThumbnail(
                    uid = revisionUid,
                    result = thumbnail?.let { Result.success(it) }
                        ?: Result.failure(ProtonDriveSdkException("Thumbnail not found"))
                )
            )
        }
    }

    override fun trashNodes(nodeUids: List<NodeUid>): Flow<NodeResultPair> =
        updateNodes(nodeUids) { node ->
            nodes[nodeKey(node.uid)] = node.withChanges(trashTime = trashTime ?: Instant.EPOCH)
        }

    override fun restoreNodes(nodeUids: List<NodeUid>): Flow<NodeResultPair> =
        updateNodes(nodeUids) { node -> nodes[nodeKey(node.uid)] = node.withChanges(trashTime = null) }

    override fun deleteNodes(nodeUids: List<NodeUid>): Flow<NodeResultPair> =
        updateNodes(nodeUids) { node -> nodes.remove(nodeKey(node.uid)) }

    override suspend fun emptyTrash() {
        emptyTrashCount++
        nodes.values.removeAll { node -> node.trashTime != null }
    }

    override suspend fun leaveSharedNode(nodeUid: NodeUid) {
        leftNodeUids += nodeUid
    }

    override suspend fun reportRecentlyAccessed(items: List<RecentlyAccessedReportItem>) {
        reportedRecentlyAccessed += items
    }

    override fun enumerateTrashNodeUids(): Flow<NodeUid> = notFaked(OWNER, "enumerateTrashNodeUids")

    override fun enumerateSharedNodeUids(): Flow<NodeUid> = notFaked(OWNER, "enumerateSharedNodeUids")

    override fun close() {
        closed = true
    }

    /** Applies [update] to each known node and reports [nodeNotFound] for the others. */
    protected fun updateNodes(nodeUids: List<NodeUid>, update: (Node) -> Unit): Flow<NodeResultPair> = flow {
        nodeUids.forEach { nodeUid ->
            val node = findNode(nodeUid)
            if (node == null) {
                emit(NodeResultPair.Failure(nodeUid, nodeNotFound(nodeUid)))
            } else {
                update(node)
                emit(NodeResultPair.Success(nodeUid))
            }
        }
    }

    // The SDK resolves a uid by its value; NodeUid and ParentNodeUid of the same value are not equal.
    protected fun nodeKey(nodeUid: NodeUid): NodeUid =
        nodes.keys.firstOrNull { key -> key.value == nodeUid.value } ?: nodeUid

    fun findNode(nodeUid: NodeUid): Node? = nodes[nodeKey(nodeUid)]

    private companion object {
        const val OWNER = "TestProtonSdkClient"
    }
}
