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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import me.proton.drive.sdk.ProgressUpdate
import me.proton.drive.sdk.entity.FileUploaderRequest
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.PhotosUploaderRequest
import me.proton.drive.sdk.entity.RevisionUid
import me.proton.drive.sdk.entity.ThumbnailType
import me.proton.drive.sdk.entity.UploadResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.channels.Channels

@OptIn(ExperimentalCoroutinesApi::class)
class TestUploadersTest {

    @Test
    fun `the Drive uploader records the request and hands out the next uploader, then new ones`() = runTest {
        val client = TestProtonDriveClient()
        val next = TestUploader()
        client.nextUploaders += next

        val first = client.uploader(FILE_REQUEST)
        val second = client.uploader(FILE_REQUEST)

        assertSame(next, first)
        assertTrue(second is TestUploader)
        assertEquals(listOf(first, second), client.createdUploaders)
        assertEquals(listOf(FILE_REQUEST, FILE_REQUEST), client.uploaderRequests)
        assertTrue(client.nextUploaders.isEmpty())
    }

    @Test
    fun `concurrent uploader calls record every request and hand out each next uploader once`() = runTest {
        val client = TestProtonDriveClient()
        val next = List(CONCURRENT_CALLS / 2) { TestUploader() }
        client.nextUploaders += next

        val handedOut = withContext(Dispatchers.Default) {
            List(CONCURRENT_CALLS) { async { client.uploader(FILE_REQUEST) } }.awaitAll()
        }

        assertEquals(CONCURRENT_CALLS, client.uploaderRequests.size)
        assertEquals(handedOut.toSet(), client.createdUploaders.toSet())
        assertEquals(CONCURRENT_CALLS, client.createdUploaders.toSet().size)
        assertTrue(handedOut.containsAll(next))
    }

    @Test
    fun `the Photos uploader records the request and hands out the next uploader, then new ones`() = runTest {
        val client = TestProtonPhotosClient()
        val next = TestUploader()
        client.nextUploaders += next

        val first = client.uploader(PHOTOS_REQUEST)
        val second = client.uploader(PHOTOS_REQUEST)

        assertSame(next, first)
        assertTrue(second is TestUploader)
        assertEquals(listOf(first, second), client.createdUploaders)
        assertEquals(listOf(PHOTOS_REQUEST, PHOTOS_REQUEST), client.uploaderRequests)
    }

    @Test
    fun `concurrent Photos uploader calls record every request and hand out each next uploader once`() = runTest {
        val client = TestProtonPhotosClient()
        val next = List(CONCURRENT_CALLS / 2) { TestUploader() }
        client.nextUploaders += next

        val handedOut = withContext(Dispatchers.Default) {
            List(CONCURRENT_CALLS) { async { client.uploader(PHOTOS_REQUEST) } }.awaitAll()
        }

        assertEquals(CONCURRENT_CALLS, client.uploaderRequests.size)
        assertEquals(handedOut.toSet(), client.createdUploaders.toSet())
        assertEquals(CONCURRENT_CALLS, client.createdUploaders.toSet().size)
        assertTrue(handedOut.containsAll(next))
    }

    @Test
    fun `uploadFromStream reads and closes the channel, records its arguments and hands out the next controller`() =
        runTest {
            val uploader = TestUploader()
            val next = TestUploadController()
            uploader.nextControllers += next
            val content = ByteArray(CONTENT_SIZE) { index -> index.toByte() }
            val channel = Channels.newChannel(ByteArrayInputStream(content))
            val thumbnails = mapOf(ThumbnailType.THUMBNAIL to byteArrayOf(1))
            val sha1 = byteArrayOf(2)

            val first = uploader.uploadFromStream(this, channel, thumbnails) { sha1 }
            val recordedChannel = uploader.channel
            val recordedContent = uploader.content
            val recordedThumbnails = uploader.thumbnails
            val recordedSha1 = uploader.sha1Provider?.invoke()
            val second = uploader.uploadFromStream(this, Channels.newChannel(ByteArrayInputStream(byteArrayOf())))

            assertSame(next, first)
            assertTrue(second is TestUploadController)
            assertEquals(listOf(first, second), uploader.createdControllers)
            assertSame(channel, recordedChannel)
            assertFalse(channel.isOpen)
            assertArrayEquals(content, recordedContent)
            assertSame(thumbnails, recordedThumbnails)
            assertSame(sha1, recordedSha1)
            assertEquals(emptyMap<ThumbnailType, ByteArray>(), uploader.thumbnails)
            assertEquals(null, uploader.sha1Provider)
        }

    @Test
    fun `uploader cancel and close are recorded`() = runTest {
        val uploader = TestUploader()

        uploader.cancel()
        uploader.close()

        assertTrue(uploader.cancelled)
        assertTrue(uploader.closed)
    }

    @Test
    fun `awaitCompletion waits for the completion, returns its result and fails with its error itself`() = runTest {
        val controller = TestUploadController()
        val awaiting = async { controller.awaitCompletion() }
        runCurrent()
        assertFalse(awaiting.isCompleted)

        controller.completion.complete(UPLOAD_RESULT)
        assertEquals(UPLOAD_RESULT, awaiting.await())

        val error = IllegalStateException("boom", IllegalArgumentException("cause"))
        val failing = TestUploadController().apply { completion.completeExceptionally(error) }
        assertSame(error, runCatching { failing.awaitCompletion() }.exceptionOrNull())
    }

    @Test
    fun `the controller emits the progress and resumes when paused`() = runTest {
        val controller = TestUploadController()
        val update = ProgressUpdate(bytesCompleted = 1, bytesInTotal = 2)
        controller.progress.value = update

        controller.pause()
        val resumedWhenPaused = controller.tryResume(this)
        val resumedWhenRunning = controller.tryResume(this)

        assertEquals(update, controller.progressFlow.first())
        assertTrue(resumedWhenPaused)
        assertFalse(resumedWhenRunning)
        assertFalse(controller.isPaused())
        assertEquals(2, controller.tryResumeCount)
    }

    @Test
    fun `controller cancel, dispose and close are recorded`() = runTest {
        val controller = TestUploadController()

        controller.cancel()
        controller.dispose()
        controller.close()

        assertTrue(controller.cancelled)
        assertTrue(controller.disposed)
        assertTrue(controller.closed)
    }

    @Test
    fun `the cancellation token sources are not faked`() {
        assertThrows(NotFakedError::class.java) { TestUploader().cancellationTokenSource }
        assertThrows(NotFakedError::class.java) { TestUploadController().cancellationTokenSource }
    }

    private companion object {
        const val CONCURRENT_CALLS = 200
        const val CONTENT_SIZE = 20_000
        val FILE_REQUEST = FileUploaderRequest(
            parentFolderUid = NodeUid("volume-id~folder-id"),
            name = "name",
            mediaType = "text/plain",
            fileSize = 3,
            lastModificationTime = null,
            overrideExistingDraftByOtherClient = false
        )
        val PHOTOS_REQUEST = PhotosUploaderRequest(
            name = "name",
            mediaType = "image/jpeg",
            fileSize = 3,
            lastModificationTime = null,
            captureTime = null,
            overrideExistingDraftByOtherClient = false
        )
        val UPLOAD_RESULT = UploadResult(NodeUid("volume-id~file-id"), RevisionUid("volume-id~file-id~revision-id"))
    }
}
