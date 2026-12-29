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

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import me.proton.core.network.domain.ApiResult
import java.io.EOFException
import java.io.IOException
import java.net.ProtocolException
import java.net.UnknownServiceException
import javax.net.ssl.SSLException

/** Which way an image is downloaded; decides whether a failure is a proxy or a source error. */
internal enum class RemoteImageRoute {
    PROXY,
    SOURCE;

    fun error(reason: RemoteImageError.Reason): RemoteImageError = when (this) {
        PROXY -> RemoteImageError.Proxy(reason)
        SOURCE -> RemoteImageError.Source(reason)
    }
}

/**
 * Maps a network [IOException] to a [RemoteImageError], dropping the exception and its message,
 * which can contain the host. A cancelled coroutine is rethrown as a cancellation instead.
 */
internal suspend fun RemoteImageRoute.toRemoteImageError(error: IOException): RemoteImageError {
    currentCoroutineContext().ensureActive()
    return when (error) {
        is ProtocolException, is EOFException -> error(RemoteImageError.Reason.MALFORMED_RESPONSE)
        is SSLException -> error(RemoteImageError.Reason.UNKNOWN)
        // Thrown when an unencrypted connection is refused (the app allows none), e.g. after a
        // redirect from https to http; not a connectivity problem.
        is UnknownServiceException -> error(RemoteImageError.Reason.INSECURE_CONNECTION)
        else -> RemoteImageError.NoConnection()
    }
}

/** Maps a failed proxy call to a [RemoteImageError] without keeping its cause or message. */
// ApiResult.Error belongs to Proton Core: keep a fallback for a subtype it may add
@Suppress("REDUNDANT_ELSE_IN_WHEN")
internal fun ApiResult.Error.toRemoteImageError(): RemoteImageError = when (this) {
    is ApiResult.Error.Http -> RemoteImageError.Http(httpCode)
    is ApiResult.Error.Parse -> RemoteImageError.Proxy(RemoteImageError.Reason.MALFORMED_RESPONSE)
    is ApiResult.Error.Certificate -> RemoteImageError.Proxy(RemoteImageError.Reason.UNKNOWN)
    is ApiResult.Error.Connection -> RemoteImageError.NoConnection()
    else -> RemoteImageError.Proxy(RemoteImageError.Reason.UNKNOWN)
}
