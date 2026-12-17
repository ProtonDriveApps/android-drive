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

package me.proton.core.drive.remote.image.domain.entity

/**
 * Why a remote image could not be loaded.
 *
 * Image URLs and their hosts are personal data (they reveal what a file links to), and platform
 * exceptions embed them in their messages (`UnknownHostException`, redirects, …). No subclass may
 * therefore carry the image URL, its host, an original exception or its message: the messages
 * below are fixed, no cause is kept, and suppressed exceptions are disabled so that nothing can
 * be attached later.
 */
sealed class RemoteImageError(message: String) : Exception(message, null, false, true) {

    /** The image is larger than `ConfigurationProvider.maxMarkdownRemoteImageSize`, whichever route it came from. */
    class TooLarge : RemoteImageError("Remote image is too large")

    /** The request could not reach the server (no network, timeout, connection lost). */
    class NoConnection : RemoteImageError("Remote image could not be loaded without a connection")

    /** The server answered with a non-successful HTTP status [code]. */
    class Http(val code: Int) : RemoteImageError("Remote image request failed with HTTP $code")

    /** Loading through Proton's image proxy failed for [reason]. */
    class Proxy(val reason: Reason) : RemoteImageError("Remote image proxy failed: $reason")

    /** Loading directly from the image's source failed for [reason]. */
    class Source(val reason: Reason) : RemoteImageError("Remote image source failed: $reason")

    enum class Reason {
        /** The URL is not an `http` or `https` URL. */
        INVALID_URL,

        /** The response is not usable: empty, cut short, or not a body at all. */
        MALFORMED_RESPONSE,

        /** The image would need an unencrypted connection, which the app does not allow. */
        INSECURE_CONNECTION,

        /** The image could not be written to or moved in local storage. */
        STORAGE,

        /** Any other failure. */
        UNKNOWN,
    }
}
