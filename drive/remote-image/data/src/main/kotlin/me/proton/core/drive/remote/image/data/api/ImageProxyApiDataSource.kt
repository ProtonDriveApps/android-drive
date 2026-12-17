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

package me.proton.core.drive.remote.image.data.api

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.remote.image.data.extension.RemoteImageRoute
import me.proton.core.drive.remote.image.data.extension.toRemoteImageError
import me.proton.core.drive.remote.image.data.extension.writeImageTo
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import me.proton.core.network.data.ApiProvider
import me.proton.core.network.domain.ApiException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import javax.inject.Inject

class ImageProxyApiDataSource @Inject constructor(
    private val apiProvider: ApiProvider,
    private val configurationProvider: ConfigurationProvider,
) {

    /**
     * Downloads [url] through the image proxy into [target].
     *
     * @throws RemoteImageError on any failure; never one that carries the URL.
     */
    suspend fun downloadImage(userId: UserId, url: String, target: File) {
        if (url.toHttpUrlOrNull() == null) {
            throw RemoteImageError.Proxy(RemoteImageError.Reason.INVALID_URL)
        }
        val body = coRunCatchingException {
            apiProvider.get<ImageProxyApi>(userId).invoke { getImage(url) }.valueOrThrow
        }.getOrElse { error ->
            // A failure that races with the caller's cancellation surfaces as the cancellation.
            currentCoroutineContext().ensureActive()
            // The cause of a failure can carry the image URL, so it is never kept.
            throw error.toProxyImageError()
        }
        body.writeImageTo(target, RemoteImageRoute.PROXY, configurationProvider.maxMarkdownRemoteImageSize)
    }

    private fun Throwable.toProxyImageError(): RemoteImageError = when (this) {
        is ApiException -> error.toRemoteImageError()
        // Retrofit has no body for a 204 or 205 and throws a NullPointerException; Core rethrows
        // anything that is not an IOException.
        is NullPointerException -> RemoteImageError.Proxy(RemoteImageError.Reason.MALFORMED_RESPONSE)
        else -> RemoteImageError.Proxy(RemoteImageError.Reason.UNKNOWN)
    }
}
