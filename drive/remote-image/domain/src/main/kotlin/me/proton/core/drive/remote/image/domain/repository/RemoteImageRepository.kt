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

package me.proton.core.drive.remote.image.domain.repository

import me.proton.core.domain.entity.UserId
import java.io.File

/**
 * Loads remote images without revealing the user to the image host.
 *
 * Every download fails with a [me.proton.core.drive.remote.image.domain.entity.RemoteImageError],
 * except for cancellation, which is always propagated.
 */
interface RemoteImageRepository {

    /** The image cached for [url] by an earlier download, or `null`. Makes no request. */
    suspend fun getCachedImage(userId: UserId, url: String): File?

    /** Downloads [url] through Proton's image proxy and stores it in the user's cache. */
    suspend fun fetchImageFromProxy(userId: UserId, url: String): File

    /**
     * Downloads [url] directly from its host, without cookies, Proton headers or an HTTP cache,
     * and stores it in the user's cache under [url] as given (also when an `http` URL is loaded
     * over `https`), like an image from the proxy.
     */
    suspend fun fetchImageFromSource(userId: UserId, url: String): File

    /** Removes the image cached for [url], if any. */
    suspend fun removeCachedImage(userId: UserId, url: String)
}
