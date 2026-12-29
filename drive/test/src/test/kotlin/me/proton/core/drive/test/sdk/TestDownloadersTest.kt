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
import me.proton.drive.sdk.entity.FileDownloaderRequest
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.PhotosDownloaderRequest
import me.proton.drive.sdk.entity.RevisionUid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.channels.Channels

@OptIn(ExperimentalCoroutinesApi::class)
class TestDownloadersTest {

    @Test
    fun `the Drive downloader records the request and hands out the next downloader, then new ones`() = runTest {
        val client = TestProtonDriveClient()
        val next = TestDownloader()
        client.nextDownloaders += next
        val request = FileDownloaderRequest(REVISION_UID, noWaiting = false)

        val first = client.downloader(request)
        val second = client.downloader(request)

        assertSame(next, first)
        assertTrue(second is TestDownloader)
        assertEquals(listOf(first, second), client.createdDownloaders)
        assertEquals(listOf(request, request), client.downloaderRequests)
        assertTrue(client.nextDownloaders.isEmpty())
    }

    @Test
    fun `concurrent downloader calls record every request and hand out each next downloader once`() = runTest {
        val client = TestProtonDriveClient()
        val next = List(CONCURRENT_CALLS / 2) { TestDownloader() }
        client.nextDownloaders += next
        val request = FileDownloaderRequest(REVISION_UID, noWaiting = false)

        val handedOut = withContext(Dispatchers.Default) {
            List(CONCURRENT_CALLS) { async { client.downloader(request) } }.awaitAll()
        }

        assertEquals(CONCURRENT_CALLS, client.downloaderRequests.size)
        assertEquals(handedOut.toSet(), client.createdDownloaders.toSet())
        assertEquals(CONCURRENT_CALLS, client.createdDownloaders.toSet().size)
        assertTrue(handedOut.containsAll(next))
    }

    @Test
    fun `the Photos downloader records the request and hands out the next downloader, then new ones`() = runTest {
        val client = TestProtonPhotosClient()
        val next = TestDownloader()
        client.nextDownloaders += next
        val request = PhotosDownloaderRequest(NODE_UID)

        val first = client.downloader(request)
        val second = client.downloader(request)

        assertSame(next, first)
        assertTrue(second is TestDownloader)
        assertEquals(listOf(first, second), client.createdDownloaders)
        assertEquals(listOf(request, request), client.downloaderRequests)
    }

    @Test
    fun `concurrent Photos downloader calls record every request and hand out each next downloader once`() = runTest {
        val client = TestProtonPhotosClient()
        val next = List(CONCURRENT_CALLS / 2) { TestDownloader() }
        client.nextDownloaders += next
        val request = PhotosDownloaderRequest(NODE_UID)

        val handedOut = withContext(Dispatchers.Default) {
            List(CONCURRENT_CALLS) { async { client.downloader(request) } }.awaitAll()
        }

        assertEquals(CONCURRENT_CALLS, client.downloaderRequests.size)
        assertEquals(handedOut.toSet(), client.createdDownloaders.toSet())
        assertEquals(CONCURRENT_CALLS, client.createdDownloaders.toSet().size)
        assertTrue(handedOut.containsAll(next))
    }

    @Test
    fun `downloadToStream writes the content, closes the channel and hands out the next controller, then new ones`() =
        runTest {
            val downloader = TestDownloader().apply { content = byteArrayOf(1, 2, 3) }
            val next = TestDownloadController()
            downloader.nextControllers += next
            val output = ByteArrayOutputStream()
            val channel = Channels.newChannel(output)

            val first = downloader.downloadToStream(this, channel)
            val recordedChannel = downloader.channel
            val second = downloader.downloadToStream(this, Channels.newChannel(ByteArrayOutputStream()))

            assertSame(next, first)
            assertTrue(second is TestDownloadController)
            assertEquals(listOf(first, second), downloader.createdControllers)
            assertSame(channel, recordedChannel)
            assertArrayEquals(byteArrayOf(1, 2, 3), output.toByteArray())
            assertFalse(channel.isOpen)
        }

    @Test
    fun `downloader cancel and close are recorded`() = runTest {
        val downloader = TestDownloader()

        downloader.cancel()
        downloader.close()

        assertTrue(downloader.cancelled)
        assertTrue(downloader.closed)
    }

    @Test
    fun `awaitCompletion waits for the completion and fails with its error itself`() = runTest {
        val controller = TestDownloadController()
        val awaiting = async { controller.awaitCompletion() }
        runCurrent()
        assertFalse(awaiting.isCompleted)

        controller.completion.complete(Unit)
        awaiting.await()

        val error = IllegalStateException("boom", IllegalArgumentException("cause"))
        val failing = TestDownloadController().apply { completion.completeExceptionally(error) }
        assertSame(error, runCatching { failing.awaitCompletion() }.exceptionOrNull())
    }

    @Test
    fun `the controller emits the progress, resumes when paused and reports the verification issue`() = runTest {
        val controller = TestDownloadController()
        val update = ProgressUpdate(bytesCompleted = 1, bytesInTotal = 2)
        controller.progress.value = update
        controller.verificationIssue = true

        controller.pause()
        val resumedWhenPaused = controller.tryResume(this)
        val resumedWhenRunning = controller.tryResume(this)

        assertEquals(update, controller.progressFlow.first())
        assertTrue(resumedWhenPaused)
        assertFalse(resumedWhenRunning)
        assertFalse(controller.isPaused())
        assertEquals(2, controller.tryResumeCount)
        assertTrue(controller.isDownloadCompleteWithVerificationIssue())
    }

    @Test
    fun `controller cancel and close are recorded`() = runTest {
        val controller = TestDownloadController()

        controller.cancel()
        controller.close()

        assertTrue(controller.cancelled)
        assertTrue(controller.closed)
    }

    @Test
    fun `the cancellation token sources are not faked`() {
        assertThrows(NotFakedError::class.java) { TestDownloader().cancellationTokenSource }
        assertThrows(NotFakedError::class.java) { TestDownloadController().cancellationTokenSource }
    }

    private companion object {
        const val CONCURRENT_CALLS = 200
        val REVISION_UID = RevisionUid("volume-id~file-id~revision-id")
        val NODE_UID = NodeUid("volume-id~photo-id")
    }
}
