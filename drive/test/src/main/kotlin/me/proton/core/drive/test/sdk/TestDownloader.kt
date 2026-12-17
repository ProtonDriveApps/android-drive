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

import kotlinx.coroutines.CoroutineScope
import me.proton.drive.sdk.CancellationTokenSource
import me.proton.drive.sdk.DownloadController
import me.proton.drive.sdk.Downloader
import java.nio.ByteBuffer
import java.nio.channels.WritableByteChannel
import java.util.Collections

/** State-based [Downloader]; override a member to fail. */
open class TestDownloader : Downloader {

    /** Handed out by [downloadToStream] in order; a new [TestDownloadController] when empty. Thread-safe. */
    val nextControllers: MutableList<TestDownloadController> = Collections.synchronizedList(mutableListOf())
    val createdControllers: MutableList<TestDownloadController> = Collections.synchronizedList(mutableListOf())

    /** Written to the channel by [downloadToStream]. */
    var content: ByteArray = ByteArray(0)

    /** The channel passed to [downloadToStream]. */
    var channel: WritableByteChannel? = null
        protected set
    var cancelled: Boolean = false
        private set
    var closed: Boolean = false
        private set

    // The SDK's CancellationTokenSource has an internal constructor; cancel() is faked instead.
    override val cancellationTokenSource: CancellationTokenSource
        get() = notFaked(OWNER, "cancellationTokenSource")

    /** Writes [content] and closes the channel, as the SDK owns it once this returns. */
    override suspend fun downloadToStream(
        coroutineScope: CoroutineScope,
        channel: WritableByteChannel
    ): DownloadController {
        this.channel = channel
        channel.use { owned -> owned.write(ByteBuffer.wrap(content)) }
        return synchronized(nextControllers) {
            (nextControllers.removeFirstOrNull() ?: TestDownloadController()).also { createdControllers += it }
        }
    }

    override suspend fun cancel() {
        cancelled = true
    }

    override fun close() {
        closed = true
    }

    private companion object {
        const val OWNER = "TestDownloader"
    }
}
