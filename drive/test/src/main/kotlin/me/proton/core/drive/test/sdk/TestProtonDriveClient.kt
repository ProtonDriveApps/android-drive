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
import me.proton.drive.sdk.Downloader
import me.proton.drive.sdk.ExperimentalSearchApi
import me.proton.drive.sdk.ProtonDriveClient
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.Uploader
import me.proton.drive.sdk.entity.AvailableNameTarget
import me.proton.drive.sdk.entity.Device
import me.proton.drive.sdk.entity.DeviceType
import me.proton.drive.sdk.entity.DeviceUid
import me.proton.drive.sdk.entity.DriveEvent
import me.proton.drive.sdk.entity.DriveEventId
import me.proton.drive.sdk.entity.DriveSearchLogicalIndex
import me.proton.drive.sdk.entity.DriveSearchWorkSchedule
import me.proton.drive.sdk.entity.FileDownloaderRequest
import me.proton.drive.sdk.entity.FileRevisionUploaderRequest
import me.proton.drive.sdk.entity.FileUploaderRequest
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.LegacyNodeUid
import me.proton.drive.sdk.entity.NodeMoveItem
import me.proton.drive.sdk.entity.NodeResultPair
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.ParentNodeUid
import me.proton.drive.sdk.entity.ScopeId
import me.proton.drive.sdk.entity.SearchHit
import java.time.OffsetDateTime
import java.util.Collections

/** State-based [ProtonDriveClient]; see [TestProtonSdkClient] for the shared state. */
open class TestProtonDriveClient : TestProtonSdkClient(), ProtonDriveClient {

    /** The name [getAvailableName] returns for a requested name; the requested name when absent. */
    val availableNames: MutableMap<String, String> = mutableMapOf()

    /** The uid [createFolder] gives the folder created with a name; generated when absent. */
    val newFolderUids: MutableMap<String, NodeUid> = mutableMapOf()

    val devices: MutableMap<DeviceUid, Device> = mutableMapOf()

    val availableNameRequests: MutableList<AvailableNameRequest> = mutableListOf()
    val createdFolders: MutableList<CreatedFolder> = mutableListOf()
    val moves: MutableList<Move> = mutableListOf()
    val renamedDevices: MutableList<Pair<DeviceUid, String>> = mutableListOf()

    /** Handed out by [downloader] in order; a new [TestDownloader] when empty. Thread-safe, like the requests. */
    val nextDownloaders: MutableList<TestDownloader> = Collections.synchronizedList(mutableListOf())
    val downloaderRequests: MutableList<FileDownloaderRequest> = Collections.synchronizedList(mutableListOf())
    val createdDownloaders: MutableList<TestDownloader> = Collections.synchronizedList(mutableListOf())

    /** Handed out by [uploader] in order; a new [TestUploader] when empty. Thread-safe, like the requests. */
    val nextUploaders: MutableList<TestUploader> = Collections.synchronizedList(mutableListOf())
    val uploaderRequests: MutableList<FileUploaderRequest> = Collections.synchronizedList(mutableListOf())
    val createdUploaders: MutableList<TestUploader> = Collections.synchronizedList(mutableListOf())

    override suspend fun getAvailableName(
        parentFolderUid: NodeUid,
        name: String,
        target: AvailableNameTarget
    ): String {
        availableNameRequests += AvailableNameRequest(parentFolderUid, name, target)
        return availableNames[name] ?: name
    }

    override suspend fun createFolder(
        parentFolderUid: NodeUid,
        name: String,
        lastModificationTime: OffsetDateTime?
    ): FolderNode {
        val volumeId = LegacyNodeUid(parentFolderUid.value).volumeId
        val folder = folderNode(
            uid = newFolderUids[name] ?: LegacyNodeUid(volumeId, "created-folder-${createdFolders.size + 1}"),
            parentUid = ParentNodeUid(parentFolderUid.value),
            treeEventScopeId = ScopeId(volumeId),
            name = Result.success(name)
        )
        nodes[folder.uid] = folder
        createdFolders += CreatedFolder(parentFolderUid, name, lastModificationTime, folder)
        return folder
    }

    override fun moveNodes(items: List<NodeMoveItem>, targetParentFolderUid: NodeUid): Flow<NodeResultPair> = flow {
        moves += Move(items, targetParentFolderUid)
        items.forEach { item ->
            val node = findNode(item.nodeUid)
            if (node == null) {
                emit(NodeResultPair.Failure(item.nodeUid, nodeNotFound(item.nodeUid)))
            } else {
                nodes[nodeKey(item.nodeUid)] = node.withChanges(
                    parentUid = ParentNodeUid(targetParentFolderUid.value),
                    name = Result.success(item.targetName)
                )
                emit(NodeResultPair.Success(item.nodeUid))
            }
        }
    }

    override fun enumerateDevices(): Flow<Device> = flow {
        devices.values.toList().forEach { device -> emit(device) }
    }

    override suspend fun renameDevice(deviceUid: DeviceUid, name: String): Device {
        val device = devices[deviceUid] ?: throw deviceNotFound()
        renamedDevices += deviceUid to name
        return device.copy(name = Result.success(name)).also { renamed -> devices[deviceUid] = renamed }
    }

    override suspend fun deleteDevice(deviceUid: DeviceUid) {
        devices.remove(deviceUid) ?: throw deviceNotFound()
    }

    override suspend fun downloader(request: FileDownloaderRequest): Downloader {
        // One lock so the request, hand-out and record stay in the same order across threads
        return synchronized(nextDownloaders) {
            downloaderRequests += request
            (nextDownloaders.removeFirstOrNull() ?: TestDownloader()).also { createdDownloaders += it }
        }
    }

    override suspend fun uploader(request: FileUploaderRequest): Uploader {
        // One lock so the request, hand-out and record stay in the same order across threads
        return synchronized(nextUploaders) {
            uploaderRequests += request
            (nextUploaders.removeFirstOrNull() ?: TestUploader()).also { createdUploaders += it }
        }
    }

    override suspend fun uploader(request: FileRevisionUploaderRequest): Uploader =
        notFaked(OWNER, "uploader(FileRevisionUploaderRequest)")

    override suspend fun getMyFilesFolder(): FolderNode = notFaked(OWNER, "getMyFilesFolder")

    override fun enumerateFolderChildrenNodeUids(folderUid: NodeUid): Flow<NodeUid> =
        notFaked(OWNER, "enumerateFolderChildrenNodeUids")

    override fun enumerateEvents(scopeId: ScopeId, cursorEventId: DriveEventId?): Flow<DriveEvent> =
        notFaked(OWNER, "enumerateEvents")

    override fun enumerateSharedWithMeNodeUids(): Flow<NodeUid> = notFaked(OWNER, "enumerateSharedWithMeNodeUids")

    override suspend fun createDevice(name: String, type: DeviceType): Device = notFaked(OWNER, "createDevice")

    @ExperimentalSearchApi
    override suspend fun updateSearchIndexes(): DriveSearchWorkSchedule = notFaked(OWNER, "updateSearchIndexes")

    @ExperimentalSearchApi
    override suspend fun processSearchExtractionQueue(): DriveSearchWorkSchedule =
        notFaked(OWNER, "processSearchExtractionQueue")

    @ExperimentalSearchApi
    override suspend fun removeNodeFromSearchIndexes(nodeUids: List<NodeUid>) =
        notFaked(OWNER, "removeNodeFromSearchIndexes")

    @ExperimentalSearchApi
    override fun query(index: DriveSearchLogicalIndex, query: String): Flow<SearchHit> = notFaked(OWNER, "query")

    data class AvailableNameRequest(
        val parentFolderUid: NodeUid,
        val name: String,
        val target: AvailableNameTarget
    )

    data class CreatedFolder(
        val parentFolderUid: NodeUid,
        val name: String,
        val lastModificationTime: OffsetDateTime?,
        val folder: FolderNode
    )

    data class Move(
        val items: List<NodeMoveItem>,
        val targetParentFolderUid: NodeUid
    )

    private companion object {
        const val OWNER = "TestProtonDriveClient"

        fun deviceNotFound() = ProtonDriveSdkException("Device not found")
    }
}
