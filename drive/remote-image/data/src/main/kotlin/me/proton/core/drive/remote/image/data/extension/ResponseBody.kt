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

package me.proton.core.drive.remote.image.data.extension

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException

private const val READ_SIZE = 8_192L

/**
 * Writes this body into [target], closing it in every case.
 *
 * Everything that touches the body, reading and closing alike, runs on [Dispatchers.IO]: closing a
 * partly read body reads or writes the socket, which must not happen on the caller's thread (the
 * main thread throws `NetworkOnMainThreadException`), and the body is never closed from a second
 * thread while it is being read. Cancellation is checked between reads, so a cancelled caller stops
 * the download after the current read; a stalled read ends at the client's read timeout, or earlier
 * when the caller cancels the underlying call. A caller cancelled before the copy starts still gets
 * the body closed, on [Dispatchers.IO].
 *
 * Rejects a body larger than [maxSize] up front when `Content-Length` says so, and otherwise as
 * soon as more than [maxSize] bytes have been read (exactly [maxSize] is accepted). Rejects an
 * empty body. The content type is not checked: whether the bytes are an image is decided by
 * decoding them. The caller owns [target] and deletes it on failure.
 *
 * @throws RemoteImageError on any failure, or [CancellationException].
 */
internal suspend fun ResponseBody.writeImageTo(
    target: File,
    route: RemoteImageRoute,
    maxSize: Bytes,
) {
    var started = false
    try {
        withContext(Dispatchers.IO) {
            started = true
            copyImageTo(target, route, maxSize)
        }
    } catch (e: CancellationException) {
        // `withContext` drops its block when the caller is cancelled before the block starts.
        if (!started) {
            withContext(NonCancellable + Dispatchers.IO) { closeQuietly() }
        }
        throw e
    }
}

// The cause of an unexpected failure is not kept: it could carry a path or a host.
@Suppress("SwallowedException", "TooGenericExceptionCaught")
private suspend fun ResponseBody.copyImageTo(target: File, route: RemoteImageRoute, maxSize: Bytes) {
    try {
        use { body -> body.copyCheckedTo(target, route, maxSize) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        // E.g. an `IllegalStateException` from a closed source or an exception thrown by close.
        currentCoroutineContext().ensureActive()
        throw route.error(RemoteImageError.Reason.UNKNOWN)
    }
}

private suspend fun ResponseBody.copyCheckedTo(target: File, route: RemoteImageRoute, maxSize: Bytes) {
    if (contentLength() > maxSize.value) {
        throw RemoteImageError.TooLarge()
    }
    val size = source().copyTo(target, maxSize, route)
    if (size == 0L) {
        throw route.error(RemoteImageError.Reason.MALFORMED_RESPONSE)
    }
}

// Only called on the way out of a cancellation, which must not be replaced by a failed close.
@Suppress("SwallowedException", "TooGenericExceptionCaught")
private fun ResponseBody.closeQuietly() {
    try {
        close()
    } catch (e: RuntimeException) {
        // Nothing to do: the connection is released by the client.
    }
}

// The cause would carry a file path; the domain error is all callers need.
@Suppress("SwallowedException")
private suspend fun BufferedSource.copyTo(target: File, maxSize: Bytes, route: RemoteImageRoute): Long = try {
    target.sink().buffer().use { sink -> copyTo(sink, maxSize, route) }
} catch (e: IOException) {
    // Reading errors are mapped in the loop below; what is left comes from the file.
    currentCoroutineContext().ensureActive()
    throw route.error(RemoteImageError.Reason.STORAGE)
}

private suspend fun BufferedSource.copyTo(sink: BufferedSink, maxSize: Bytes, route: RemoteImageRoute): Long {
    val buffer = Buffer()
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = try {
            read(buffer, READ_SIZE)
        } catch (e: IOException) {
            throw route.toRemoteImageError(e)
        }
        if (read == -1L) {
            return total
        }
        total += read
        if (total > maxSize.value) {
            throw RemoteImageError.TooLarge()
        }
        sink.write(buffer, read)
    }
}
