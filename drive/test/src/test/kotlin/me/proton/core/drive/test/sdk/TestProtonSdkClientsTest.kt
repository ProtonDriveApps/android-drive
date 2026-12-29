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

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import me.proton.core.drive.link.domain.extension.isNotExists
import me.proton.core.drive.test.provider.TestProtonDriveClientProvider
import me.proton.core.drive.test.provider.TestProtonPhotosClientProvider
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkError
import me.proton.drive.sdk.entity.AvailableNameTarget
import me.proton.drive.sdk.entity.Device
import me.proton.drive.sdk.entity.DeviceUid
import me.proton.drive.sdk.entity.FileDownloaderRequest
import me.proton.drive.sdk.entity.FileUploaderRequest
import me.proton.drive.sdk.entity.LegacyNodeUid
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.NodeMoveItem
import me.proton.drive.sdk.entity.NodeResultPair
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.ParentNodeUid
import me.proton.drive.sdk.entity.PhotoNode
import me.proton.drive.sdk.entity.PhotoTag
import me.proton.drive.sdk.entity.PhotoDuplicateMatch
import me.proton.drive.sdk.entity.PhotoDuplicateMatchType
import me.proton.drive.sdk.entity.PhotoDuplicateQuery
import me.proton.drive.sdk.entity.PhotoTagsUpdate
import me.proton.drive.sdk.entity.PhotosDownloaderRequest
import me.proton.drive.sdk.entity.PhotosUploaderRequest
import me.proton.drive.sdk.entity.RecentlyAccessedReportItem
import me.proton.drive.sdk.entity.RevisionThumbnail
import me.proton.drive.sdk.entity.RevisionUid
import me.proton.drive.sdk.entity.ThumbnailType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier
import java.time.Instant
import java.time.OffsetDateTime

class TestProtonSdkClientsTest {

    private val client = TestProtonDriveClient().apply {
        nodes[FILE_UID] = fileNode(uid = FILE_UID)
        trashTime = TRASH_TIME
    }

    @Test
    fun `getNode returns a seeded node and null for an unknown one`() = runTest {
        assertEquals(FILE_UID, client.getNode(FILE_UID)?.uid)
        assertNull(client.getNode(UNKNOWN_UID))
    }

    @Test
    fun `enumerateNodes emits the known nodes only`() = runTest {
        val nodes = client.enumerateNodes(listOf(UNKNOWN_UID, FILE_UID)).toList()

        assertEquals(listOf(FILE_UID), nodes.map { node -> node.uid })
    }

    @Test
    fun `trash and restore set and clear the trash time, unknown nodes fail as not found`() = runTest {
        val trashed = client.trashNodes(listOf(FILE_UID, UNKNOWN_UID)).toList()

        assertEquals(NodeResultPair.Success(FILE_UID), trashed[0])
        assertNotFound(UNKNOWN_UID, trashed[1])
        assertEquals(TRASH_TIME, client.nodes.getValue(FILE_UID).trashTime)

        val restored = client.restoreNodes(listOf(FILE_UID, UNKNOWN_UID)).toList()

        assertEquals(NodeResultPair.Success(FILE_UID), restored[0])
        assertNotFound(UNKNOWN_UID, restored[1])
        assertNull(client.nodes.getValue(FILE_UID).trashTime)
    }

    @Test
    fun `a node flow does nothing until collected`() = runTest {
        client.trashNodes(listOf(FILE_UID))

        assertNull(client.nodes.getValue(FILE_UID).trashTime)
    }

    @Test
    fun `deleteNodes removes the known nodes`() = runTest {
        val results = client.deleteNodes(listOf(FILE_UID, UNKNOWN_UID)).toList()

        assertEquals(NodeResultPair.Success(FILE_UID), results[0])
        assertNotFound(UNKNOWN_UID, results[1])
        assertFalse(FILE_UID in client.nodes)
    }

    @Test
    fun `emptyTrash removes trashed nodes only and counts the calls`() = runTest {
        val folderUid = NodeUid("volume-id~folder-id")
        client.nodes[folderUid] = folderNode(uid = folderUid)
        client.trashNodes(listOf(FILE_UID)).toList()

        client.emptyTrash()

        assertEquals(setOf(folderUid), client.nodes.keys)
        assertEquals(1, client.emptyTrashCount)
    }

    @Test
    fun `leaveSharedNode, reportRecentlyAccessed and close are recorded`() = runTest {
        val item = RecentlyAccessedReportItem(FILE_UID, Instant.EPOCH)

        client.leaveSharedNode(FILE_UID)
        client.reportRecentlyAccessed(listOf(item))
        client.close()

        assertEquals(listOf(FILE_UID), client.leftNodeUids)
        assertEquals(listOf(item), client.reportedRecentlyAccessed)
        assertTrue(client.closed)
    }

    @Test
    fun `enumerateThumbnails emits a result per requested uid and records the request`() = runTest {
        val bytes = byteArrayOf(1, 2, 3)
        client.thumbnails[REVISION_UID to ThumbnailType.THUMBNAIL] = bytes

        val thumbnails = client
            .enumerateThumbnails(listOf(REVISION_UID, UNKNOWN_REVISION_UID), ThumbnailType.THUMBNAIL)
            .toList()

        assertEquals(listOf(REVISION_UID, UNKNOWN_REVISION_UID), thumbnails.map(RevisionThumbnail::uid))
        assertArrayEquals(bytes, thumbnails[0].result.getOrThrow())
        assertTrue(thumbnails[1].result.isFailure)
        assertEquals(
            listOf(listOf(REVISION_UID, UNKNOWN_REVISION_UID) to ThumbnailType.THUMBNAIL),
            client.thumbnailRequests
        )
    }

    @Test
    fun `getAvailableName returns the configured name or the requested one and records the request`() = runTest {
        client.availableNames["a.txt"] = "a (1).txt"

        assertEquals("a (1).txt", client.getAvailableName(PARENT_UID, "a.txt", AvailableNameTarget.FILE))
        assertEquals("b", client.getAvailableName(PARENT_UID, "b", AvailableNameTarget.FOLDER))
        assertEquals(
            listOf(
                TestProtonDriveClient.AvailableNameRequest(PARENT_UID, "a.txt", AvailableNameTarget.FILE),
                TestProtonDriveClient.AvailableNameRequest(PARENT_UID, "b", AvailableNameTarget.FOLDER)
            ),
            client.availableNameRequests
        )
    }

    @Test
    fun `createFolder stores a folder under the parent and records the call`() = runTest {
        val time = OffsetDateTime.parse("2026-01-01T00:00:00Z")
        val chosenUid = NodeUid("volume-id~chosen-id")
        client.newFolderUids["chosen"] = chosenUid

        val folder = client.createFolder(PARENT_UID, "generated", time)
        val chosen = client.createFolder(PARENT_UID, "chosen")

        assertEquals("volume-id", (folder.uid as LegacyNodeUid).volumeId)
        assertEquals(chosenUid, chosen.uid)
        assertEquals(ParentNodeUid(PARENT_UID.value), folder.parentUid)
        assertEquals("generated", folder.name.getOrThrow())
        assertEquals(folder, client.nodes[folder.uid])
        assertEquals(
            listOf(
                TestProtonDriveClient.CreatedFolder(PARENT_UID, "generated", time, folder),
                TestProtonDriveClient.CreatedFolder(PARENT_UID, "chosen", null, chosen)
            ),
            client.createdFolders
        )
    }

    @Test
    fun `moveNodes applies the new parent and name to known nodes and records the call`() = runTest {
        val items = listOf(
            NodeMoveItem(FILE_UID, PARENT_UID, "file.txt", "moved.txt"),
            NodeMoveItem(UNKNOWN_UID, PARENT_UID, "x", "y")
        )

        val results = client.moveNodes(items, TARGET_UID).toList()

        assertEquals(NodeResultPair.Success(FILE_UID), results[0])
        assertNotFound(UNKNOWN_UID, results[1])
        val moved = client.nodes.getValue(FILE_UID)
        assertEquals(ParentNodeUid(TARGET_UID.value), moved.parentUid)
        assertEquals("moved.txt", moved.name.getOrThrow())
        assertEquals(listOf(TestProtonDriveClient.Move(items, TARGET_UID)), client.moves)
    }

    @Test
    fun `nodes are found by uid value whatever the uid type, as the SDK does`() = runTest {
        client.nodes[TARGET_UID] = folderNode(uid = TARGET_UID)

        client.moveNodes(listOf(NodeMoveItem(FILE_UID, PARENT_UID, "file.txt", "moved.txt")), TARGET_UID).toList()
        val parentUid = requireNotNull(client.nodes.getValue(FILE_UID).parentUid)

        assertEquals(TARGET_UID, client.getNode(parentUid)?.uid)
        assertEquals(TARGET_UID, client.findNode(parentUid)?.uid)
        assertEquals(
            listOf(NodeResultPair.Success(parentUid)),
            client.trashNodes(listOf(parentUid)).toList()
        )
    }

    @Test
    fun `devices can be enumerated, renamed and deleted, unknown ones fail`() = runTest {
        val deviceUid = DeviceUid("device-id")
        client.devices[deviceUid] = device(uid = deviceUid)

        val renamed = client.renameDevice(deviceUid, "renamed")

        assertEquals("renamed", renamed.name.getOrThrow())
        assertEquals(listOf(renamed), client.enumerateDevices().toList())
        assertEquals(listOf(deviceUid to "renamed"), client.renamedDevices)

        client.deleteDevice(deviceUid)

        assertTrue(client.devices.isEmpty())
        assertTrue(runCatching { client.renameDevice(deviceUid, "again") }.exceptionOrNull() is ProtonDriveSdkException)
        assertTrue(runCatching { client.deleteDevice(deviceUid) }.exceptionOrNull() is ProtonDriveSdkException)
    }

    @Test
    fun `enumerateDevices reads the devices when collected`() = runTest {
        val deviceUid = DeviceUid("device-id")
        client.devices[deviceUid] = device(uid = deviceUid)
        val devices = client.enumerateDevices()

        client.deleteDevice(deviceUid)

        assertEquals(emptyList<Device>(), devices.toList())
    }

    @Test
    fun `updatePhotos applies the tags to known photos and records the updates`() = runTest {
        val photos = TestProtonPhotosClient()
        photos.nodes[PHOTO_UID] = photoNode(uid = PHOTO_UID, tags = listOf(PhotoTag.Screenshot))
        val updates = listOf(
            PhotoTagsUpdate(
                PHOTO_UID,
                tagsToAdd = listOf(PhotoTag.Favorite),
                tagsToRemove = listOf(PhotoTag.Screenshot)
            ),
            PhotoTagsUpdate(UNKNOWN_UID, tagsToAdd = listOf(PhotoTag.Favorite))
        )

        val results = photos.updatePhotos(updates).toList()

        assertEquals(NodeResultPair.Success(PHOTO_UID), results[0])
        assertNotFound(UNKNOWN_UID, results[1])
        assertEquals(listOf(PhotoTag.Favorite), (photos.nodes.getValue(PHOTO_UID) as PhotoNode).tags)
        assertEquals(updates, photos.photoUpdates)
    }

    @Test
    fun `addNodes and addDevices make the seeded entries known to the client`() = runTest {
        val seeded = TestProtonDriveClient()
        val folder = folderNode(uid = TARGET_UID)
        val deviceUid = DeviceUid("device-id")

        seeded.addNodes(fileNode(uid = FILE_UID), folder)
        seeded.addDevices(device(uid = deviceUid))

        assertEquals(FILE_UID, seeded.getNode(FILE_UID)?.uid)
        assertEquals(folder, seeded.getNode(TARGET_UID))
        assertEquals(listOf(deviceUid), seeded.enumerateDevices().toList().map(Device::uid))
    }

    @Test
    fun `every field of the fakes is classified as copied input or recorded calls`() {
        CLASSIFICATION.forEach { (type, fields) ->
            val declared = type.declaredFields
                .filterNot { field -> Modifier.isStatic(field.modifiers) || field.isSynthetic }
                .map { field -> field.name }
                .toSet()

            assertEquals(type.simpleName, fields.copied + fields.recorded, declared)
        }
    }

    @Test
    fun `copy carries the Drive client's input, not its recorded calls, into the given client`() = runTest {
        val source = TestProtonDriveClient().apply {
            nodes[FILE_UID] = fileNode(uid = FILE_UID)
            trashTime = TRASH_TIME
            recordEveryCall()
            thumbnails[REVISION_UID to ThumbnailType.THUMBNAIL] = byteArrayOf(1)
            availableNames["a.txt"] = "a (1).txt"
            newFolderUids["chosen"] = TARGET_UID
            devices[DEVICE_UID] = device(uid = DEVICE_UID)
            nextDownloaders += DOWNLOADER
            nextUploaders += UPLOADER
        }
        val into = object : TestProtonDriveClient() {
            override suspend fun getAvailableName(
                parentFolderUid: NodeUid,
                name: String,
                target: AvailableNameTarget
            ): String = "overridden"
        }

        val copied = source.copy(into)

        assertSame(into, copied)
        assertEquals("overridden", copied.getAvailableName(PARENT_UID, "a.txt", AvailableNameTarget.FILE))
        assertEquals(source.nodes, copied.nodes)
        assertEquals(source.thumbnails, copied.thumbnails)
        assertEquals(TRASH_TIME, copied.trashTime)
        assertEquals(mapOf("a.txt" to "a (1).txt"), copied.availableNames)
        assertEquals(mapOf("chosen" to TARGET_UID), copied.newFolderUids)
        assertEquals(source.devices, copied.devices)
        assertEquals(listOf(DOWNLOADER), copied.nextDownloaders)
        assertEquals(listOf(UPLOADER), copied.nextUploaders)
        assertCopiedInput(TestProtonDriveClient::class.java, source, copied)
        assertRecordedEmpty(TestProtonDriveClient::class.java, copied)
    }

    @Test
    fun `copy carries the Photos client's input, not its recorded calls, into the given client`() = runTest {
        val source = TestProtonPhotosClient().apply {
            nodes[PHOTO_UID] = photoNode(uid = PHOTO_UID)
            trashTime = TRASH_TIME
            updatePhotos(listOf(PhotoTagsUpdate(PHOTO_UID, tagsToAdd = listOf(PhotoTag.Favorite)))).toList()
            downloader(PhotosDownloaderRequest(PHOTO_UID))
            uploader(PHOTOS_UPLOADER_REQUEST)
            thumbnails[PHOTO_REVISION_UID to ThumbnailType.THUMBNAIL] = byteArrayOf(1)
            nextDownloaders += DOWNLOADER
            nextUploaders += UPLOADER
            photoDuplicates["photo.jpg"] = listOf(PhotoDuplicateMatch.Removed(null))
            findPhotoDuplicates(listOf(PhotoDuplicateQuery("0", "photo.jpg")), setOf(PhotoDuplicateMatchType.Removed)) {
                byteArrayOf()
            }.toList()
        }
        val into = TestProtonPhotosClient()

        val copied = source.copy(into)

        assertSame(into, copied)
        assertEquals(source.nodes, copied.nodes)
        assertEquals(source.thumbnails, copied.thumbnails)
        assertEquals(TRASH_TIME, copied.trashTime)
        assertEquals(listOf(DOWNLOADER), copied.nextDownloaders)
        assertEquals(listOf(UPLOADER), copied.nextUploaders)
        assertEquals(source.photoDuplicates, copied.photoDuplicates)
        assertCopiedInput(TestProtonPhotosClient::class.java, source, copied)
        assertRecordedEmpty(TestProtonPhotosClient::class.java, copied)
    }

    @Test
    fun `copy keeps the given client's own seeds, which win on a clash`() = runTest {
        val ownNode = fileNode(uid = ParentNodeUid(FILE_UID.value), name = Result.success("own.txt"))
        val ownTrashTime = Instant.parse("2026-03-01T00:00:00Z")
        val ownDownloader = TestDownloader()
        val source = client.apply {
            availableNames["a.txt"] = "a (1).txt"
            availableNames["b.txt"] = "b (1).txt"
            nextDownloaders += DOWNLOADER
        }
        val into = TestProtonDriveClient().apply {
            nodes[ownNode.uid] = ownNode
            trashTime = ownTrashTime
            availableNames["a.txt"] = "a (own).txt"
            nextDownloaders += ownDownloader
        }

        source.copy(into)

        assertEquals(mapOf<NodeUid, Node>(ownNode.uid to ownNode), into.nodes)
        assertEquals(ownTrashTime, into.trashTime)
        assertEquals(mapOf("a.txt" to "a (own).txt", "b.txt" to "b (1).txt"), into.availableNames)
        assertEquals(listOf(ownDownloader, DOWNLOADER), into.nextDownloaders)
    }

    @Test
    fun `copy keeps a trash time the given client was seeded with, even the epoch`() {
        val into = TestProtonDriveClient().apply { trashTime = Instant.EPOCH }

        client.copy(into)

        assertEquals(Instant.EPOCH, into.trashTime)
    }

    @Test
    fun `copy into the client itself throws instead of queueing its fakes twice`() {
        client.nextDownloaders += DOWNLOADER

        val error = assertThrows(IllegalArgumentException::class.java) { client.copy(client) }

        assertEquals("Cannot copy a client into itself", error.message)
        assertEquals(listOf(DOWNLOADER), client.nextDownloaders)
    }

    @Test
    fun `copy carries the Drive input of a Drive client held as a plain SDK client`() {
        val sdkClient: TestProtonSdkClient = TestProtonDriveClient().apply {
            addDevices(device(uid = DEVICE_UID))
            availableNames["a.txt"] = "a (1).txt"
            nextUploaders += UPLOADER
        }
        val into = TestProtonDriveClient()

        sdkClient.copy(into)

        assertEquals(setOf(DEVICE_UID), into.devices.keys)
        assertEquals(mapOf("a.txt" to "a (1).txt"), into.availableNames)
        assertEquals(listOf(UPLOADER), into.nextUploaders)
    }

    @Test
    fun `overrideWith makes the given client the provider's, with the seeded input`() = runTest {
        val driveProvider = TestProtonDriveClientProvider().apply { client.addNodes(fileNode(uid = FILE_UID)) }
        val photosProvider = TestProtonPhotosClientProvider().apply { client.nextUploaders += UPLOADER }
        val driveInto = object : TestProtonDriveClient() {
            override suspend fun leaveSharedNode(nodeUid: NodeUid) = throw IllegalStateException("overridden")
        }
        val photosInto = TestProtonPhotosClient()

        val driveClient = driveProvider.overrideWith(driveInto)
        val photosClient = photosProvider.overrideWith(photosInto)

        assertSame(driveInto, driveClient)
        assertSame(driveInto, driveProvider.client)
        assertEquals(setOf(FILE_UID), driveProvider.client.nodes.keys)
        val thrown = runCatching { driveProvider.client.leaveSharedNode(FILE_UID) }.exceptionOrNull()
        assertEquals("overridden", thrown?.message)
        assertSame(photosInto, photosClient)
        assertSame(photosInto, photosProvider.client)
        assertEquals(listOf(UPLOADER), photosProvider.client.nextUploaders)
    }

    @Test
    fun `copy as a plain SDK client carries the shared input only`() = runTest {
        val sdkClient: TestProtonSdkClient = client
        val into = TestProtonPhotosClient()

        val copied = sdkClient.copy(into)

        assertSame(into, copied)
        assertEquals(client.nodes, copied.nodes)
        assertEquals(TRASH_TIME, copied.trashTime)
    }

    @Test
    fun `a member that is not faked throws NotFakedError naming it`() = runTest {
        val error = assertThrows(NotFakedError::class.java) { client.enumerateTrashNodeUids() }

        assertTrue(error.message.orEmpty(), error.message.orEmpty().contains("enumerateTrashNodeUids"))
    }

    private suspend fun TestProtonDriveClient.recordEveryCall() {
        enumerateThumbnails(listOf(REVISION_UID), ThumbnailType.THUMBNAIL).toList()
        leaveSharedNode(FILE_UID)
        reportRecentlyAccessed(listOf(RecentlyAccessedReportItem(FILE_UID, Instant.EPOCH)))
        emptyTrash()
        close()
        getAvailableName(PARENT_UID, "b", AvailableNameTarget.FILE)
        createFolder(PARENT_UID, "created")
        moveNodes(listOf(NodeMoveItem(FILE_UID, PARENT_UID, "file.txt", "moved.txt")), TARGET_UID).toList()
        devices[DEVICE_UID] = device(uid = DEVICE_UID)
        renameDevice(DEVICE_UID, "renamed")
        downloader(FileDownloaderRequest(REVISION_UID, noWaiting = false))
        uploader(FILE_UPLOADER_REQUEST)
    }

    // Reflective so a field classified as copied but missing from copy fails here.
    private fun assertCopiedInput(
        type: Class<*>,
        source: TestProtonSdkClient,
        copied: TestProtonSdkClient
    ) {
        val inputs = generateSequence<Class<*>>(type) { it.superclass }
            .mapNotNull { declaring -> CLASSIFICATION[declaring]?.copied?.map { name -> declaring to name } }
            .flatten()
            .toList()
        inputs.forEach { (declaring, name) ->
            val field = declaring.getDeclaredField(name).apply { isAccessible = true }
            val seeded = field.get(source)
            val unseeded = when (seeded) {
                null -> true
                is Map<*, *> -> seeded.isEmpty()
                is Collection<*> -> seeded.isEmpty()
                else -> false
            }
            assertFalse("seed $name on the source", unseeded)
            assertEquals(name, seeded, field.get(copied))
        }
    }

    private fun assertRecordedEmpty(type: Class<*>, client: TestProtonSdkClient) {
        val recorded = generateSequence<Class<*>>(type) { it.superclass }
            .mapNotNull { declaring -> CLASSIFICATION[declaring]?.recorded?.map { name -> declaring to name } }
            .flatten()
            .toList()
        assertTrue(recorded.isNotEmpty())
        recorded.forEach { (declaring, name) ->
            val value: Any? = declaring.getDeclaredField(name).apply { isAccessible = true }.get(client)
            val empty = when (value) {
                is Collection<*> -> value.isEmpty()
                is Int -> value == 0
                is Boolean -> !value
                else -> error("Unexpected recorded field $name: $value")
            }
            assertTrue("$name was copied: $value", empty)
        }
    }

    private fun assertNotFound(nodeUid: NodeUid, result: NodeResultPair) {
        val failure = result as NodeResultPair.Failure
        assertEquals(nodeUid, failure.nodeUid)
        assertEquals(ProtonSdkError.Data.NodeNotFound(nodeUid), failure.error.error?.additionalData)
        assertTrue(failure.error.isNotExists)
    }

    private data class Fields(val copied: Set<String>, val recorded: Set<String>)

    private companion object {
        val CLASSIFICATION = mapOf(
            TestProtonSdkClient::class.java to Fields(
                copied = setOf("nodes", "thumbnails", "trashTime"),
                recorded = setOf(
                    "thumbnailRequests",
                    "leftNodeUids",
                    "reportedRecentlyAccessed",
                    "emptyTrashCount",
                    "closed"
                )
            ),
            TestProtonDriveClient::class.java to Fields(
                copied = setOf("availableNames", "newFolderUids", "devices", "nextDownloaders", "nextUploaders"),
                recorded = setOf(
                    "availableNameRequests",
                    "createdFolders",
                    "moves",
                    "renamedDevices",
                    "downloaderRequests",
                    "createdDownloaders",
                    "uploaderRequests",
                    "createdUploaders"
                )
            ),
            TestProtonPhotosClient::class.java to Fields(
                copied = setOf("nextDownloaders", "nextUploaders", "photoDuplicates"),
                recorded = setOf(
                    "photoUpdates",
                    "photoDuplicateRequests",
                    "generatedSha1s",
                    "downloaderRequests",
                    "createdDownloaders",
                    "uploaderRequests",
                    "createdUploaders"
                )
            )
        )
        val DEVICE_UID = DeviceUid("device-id")
        val REVISION_UID = RevisionUid("volume-id~file-id~revision-file-id")
        val UNKNOWN_REVISION_UID = RevisionUid("volume-id~unknown-id~revision-unknown-id")
        val DOWNLOADER = TestDownloader()
        val UPLOADER = TestUploader()
        val FILE_UPLOADER_REQUEST = FileUploaderRequest(
            parentFolderUid = NodeUid("volume-id~folder-id"),
            name = "name",
            mediaType = "text/plain",
            fileSize = 3,
            lastModificationTime = null,
            overrideExistingDraftByOtherClient = false
        )
        val PHOTOS_UPLOADER_REQUEST = PhotosUploaderRequest(
            name = "name",
            mediaType = "image/jpeg",
            fileSize = 3,
            lastModificationTime = null,
            captureTime = null,
            overrideExistingDraftByOtherClient = false
        )
        val FILE_UID = NodeUid("volume-id~file-id")
        val PHOTO_UID = photoNode().uid
        val PHOTO_REVISION_UID = RevisionUid("${PHOTO_UID.value}~revision-photo-id")
        val PARENT_UID = NodeUid("volume-id~parent-id")
        val TARGET_UID = NodeUid("volume-id~target-id")
        val UNKNOWN_UID = NodeUid("volume-id~unknown-id")
        val TRASH_TIME: Instant = Instant.parse("2026-02-01T00:00:00Z")
    }
}
