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
import me.proton.drive.sdk.UploadController
import me.proton.drive.sdk.Uploader
import me.proton.drive.sdk.entity.ThumbnailType
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.ReadableByteChannel
import java.util.Collections

/** State-based [Uploader]; override a member to fail. */
open class TestUploader : Uploader {

    /** Handed out by [uploadFromStream] in order; a new [TestUploadController] when empty. Thread-safe. */
    val nextControllers: MutableList<TestUploadController> = Collections.synchronizedList(mutableListOf())
    val createdControllers: MutableList<TestUploadController> = Collections.synchronizedList(mutableListOf())

    /** The channel passed to [uploadFromStream]. */
    var channel: ReadableByteChannel? = null
        protected set

    /** The bytes [uploadFromStream] read from the channel. */
    var content: ByteArray? = null
        protected set
    var thumbnails: Map<ThumbnailType, ByteArray>? = null
        protected set
    var sha1Provider: (() -> ByteArray)? = null
        protected set
    var cancelled: Boolean = false
        private set
    var closed: Boolean = false
        private set

    // The SDK's CancellationTokenSource has an internal constructor; cancel() is faked instead.
    override val cancellationTokenSource: CancellationTokenSource
        get() = notFaked(OWNER, "cancellationTokenSource")

    /** Reads the channel to the end and closes it, as the SDK owns it once this returns. */
    override suspend fun uploadFromStream(
        coroutineScope: CoroutineScope,
        channel: ReadableByteChannel,
        thumbnails: Map<ThumbnailType, ByteArray>,
        sha1Provider: (() -> ByteArray)?
    ): UploadController {
        this.channel = channel
        this.thumbnails = thumbnails
        this.sha1Provider = sha1Provider
        content = channel.use { owned -> owned.readAll() }
        return synchronized(nextControllers) {
            (nextControllers.removeFirstOrNull() ?: TestUploadController()).also { createdControllers += it }
        }
    }

    override suspend fun cancel() {
        cancelled = true
    }

    override fun close() {
        closed = true
    }

    private fun ReadableByteChannel.readAll(): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteBuffer.allocate(BUFFER_SIZE)
        while (read(buffer) >= 0) {
            output.write(buffer.array(), 0, buffer.position())
            buffer.clear()
        }
        return output.toByteArray()
    }

    private companion object {
        const val OWNER = "TestUploader"
        const val BUFFER_SIZE = 8 * 1024
    }
}
