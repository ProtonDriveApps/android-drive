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

import me.proton.core.drive.db.test.mainRootId
import me.proton.core.drive.db.test.photoRootId
import me.proton.core.drive.db.test.photoVolumeId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.link.domain.extension.revisionUid
import me.proton.core.drive.test.provider.TestProtonDriveClientProvider
import me.proton.core.drive.test.provider.TestProtonPhotosClientProvider
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.drive.sdk.entity.Device
import me.proton.drive.sdk.entity.FileContentDigests
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.ParentNodeUid
import me.proton.drive.sdk.entity.PhotoNode
import me.proton.drive.sdk.entity.PhotoTag
import me.proton.drive.sdk.entity.ScopeId
import me.proton.core.drive.db.test.volumeId as dbVolumeId

fun TestProtonSdkClient.addNodes(vararg nodes: Node) {
    this.nodes.putAll(nodes.associateBy { node -> node.uid })
}

fun TestProtonDriveClient.addDevices(vararg devices: Device) {
    this.devices.putAll(devices.associateBy { device -> device.uid })
}

/** The SDK node of a file the db-test DSL seeded with this id: same uid, parent, name and active revision. */
fun FileId.toFileNode(
    volumeId: VolumeId = dbVolumeId,
    parentId: FolderId = mainRootId,
    claimedDigests: FileContentDigests? = null,
): FileNode = fileNode(
    uid = nodeUid(volumeId),
    parentUid = parentId.parentUid(volumeId),
    name = Result.success(id),
    treeEventScopeId = ScopeId(volumeId.id),
    activeRevision = fileRevision(
        uid = revisionUid(volumeId, revisionId = "revision-$id"),
        claimedDigests = claimedDigests,
    )
)

/** The SDK node of a photo the db-test DSL seeded with this id in the photo share. */
fun FileId.toPhotoNode(
    volumeId: VolumeId = photoVolumeId,
    parentId: FolderId = photoRootId,
    tags: List<PhotoTag> = emptyList(),
    claimedDigests: FileContentDigests? = null,
): PhotoNode = photoNode(
    uid = nodeUid(volumeId),
    parentUid = parentId.parentUid(volumeId),
    name = Result.success(id),
    treeEventScopeId = ScopeId(volumeId.id),
    activeRevision = fileRevision(
        uid = revisionUid(volumeId, revisionId = "revision-$id"),
        claimedDigests = claimedDigests,
    ),
    tags = tags
)

/** The SDK node of a folder the db-test DSL seeded with this id; a null [parentId] makes a root. */
fun FolderId.toFolderNode(volumeId: VolumeId = dbVolumeId, parentId: FolderId? = mainRootId): FolderNode = folderNode(
    uid = nodeUid(volumeId),
    parentUid = parentId?.parentUid(volumeId),
    name = Result.success(id),
    treeEventScopeId = ScopeId(volumeId.id)
)

/**
 * Copies the state the fake reads (seeded input) into [into] and returns [into]; recorded calls are never copied.
 * [into]'s own seeds survive and win on a clash. Tests swap with `provider.overrideWith(object : …)`.
 * The runtime classes decide what is copied: Drive or Photos input goes along when both clients have it.
 * Copying a client into itself throws.
 */
fun <T : TestProtonSdkClient> TestProtonSdkClient.copy(into: T): T = into.also {
    require(into !== this) { "Cannot copy a client into itself" }
    copySdkInputInto(into)
    if (this is TestProtonDriveClient && into is TestProtonDriveClient) copyDriveInputInto(into)
    if (this is TestProtonPhotosClient && into is TestProtonPhotosClient) copyPhotosInputInto(into)
}

/** Makes [into] the provider's client, carrying the current client's seeded input over with [copy]. */
fun <T : TestProtonDriveClient> TestProtonDriveClientProvider.overrideWith(into: T): T =
    client.copy(into).also { copied -> client = copied }

/** Makes [into] the provider's client, carrying the current client's seeded input over with [copy]. */
fun <T : TestProtonPhotosClient> TestProtonPhotosClientProvider.overrideWith(into: T): T =
    client.copy(into).also { copied -> client = copied }

private fun FolderId.parentUid(volumeId: VolumeId): ParentNodeUid = ParentNodeUid(nodeUid(volumeId).value)

private fun TestProtonSdkClient.copySdkInputInto(into: TestProtonSdkClient) {
    nodes.forEach { (uid, node) -> if (into.findNode(uid) == null) into.nodes[uid] = node }
    into.thumbnails.putAllAbsent(thumbnails)
    if (into.trashTime == null) into.trashTime = trashTime
}

private fun TestProtonDriveClient.copyDriveInputInto(into: TestProtonDriveClient) {
    into.availableNames.putAllAbsent(availableNames)
    into.newFolderUids.putAllAbsent(newFolderUids)
    into.devices.putAllAbsent(devices)
    nextDownloaders.copyQueueInto(into.nextDownloaders)
    nextUploaders.copyQueueInto(into.nextUploaders)
}

private fun TestProtonPhotosClient.copyPhotosInputInto(into: TestProtonPhotosClient) {
    into.photoDuplicates.putAllAbsent(photoDuplicates)
    nextDownloaders.copyQueueInto(into.nextDownloaders)
    nextUploaders.copyQueueInto(into.nextUploaders)
}

private fun <K, V> MutableMap<K, V>.putAllAbsent(from: Map<K, V>) {
    from.forEach { (key, value) -> if (key !in this) put(key, value) }
}

// Same lock as the fakes' hand-out; into's own queued fakes stay first.
private fun <E> MutableList<E>.copyQueueInto(into: MutableList<E>) {
    val queued = synchronized(this) { toList() }
    synchronized(into) { into.addAll(queued) }
}
