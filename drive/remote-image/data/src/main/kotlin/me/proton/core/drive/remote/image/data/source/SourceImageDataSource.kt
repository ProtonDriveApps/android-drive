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

package me.proton.core.drive.remote.image.data.source

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.remote.image.data.extension.RemoteImageRoute
import me.proton.core.drive.remote.image.data.extension.toRemoteImageError
import me.proton.core.drive.remote.image.data.extension.writeImageTo
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import me.proton.core.network.data.di.SharedOkHttpClient
import me.proton.core.network.domain.ApiClient
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads an image directly from its host, only when the user asks for it after a proxy failure.
 *
 * The client is derived from Core's plain shared client but strips anything that could identify
 * the user to the host: no interceptors (so no Proton headers or session), no cookies, no HTTP
 * cache and no authenticator. It is never used for Proton APIs. Requests carry only the app's
 * User-Agent ([ApiClient.userAgent], as Proton API calls send it), which names the app, its version
 * and the device, not the user.
 */
@Singleton
class SourceImageDataSource @Inject constructor(
    @SharedOkHttpClient sharedOkHttpClient: OkHttpClient,
    private val configurationProvider: ConfigurationProvider,
    private val apiClient: ApiClient,
) {
    private val client: OkHttpClient = sharedOkHttpClient.newBuilder()
        .apply {
            interceptors().clear()
            networkInterceptors().clear()
        }
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .authenticator(Authenticator.NONE)
        .proxyAuthenticator(Authenticator.NONE)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /**
     * Downloads [url] (`http` or `https` only) into [target].
     *
     * An `http` URL is loaded over `https` on the same host and path: the app does not allow
     * unencrypted connections. All network work, including closing the response, runs on
     * [Dispatchers.IO]; cancelling the caller cancels the call, which also stops a stalled connect
     * or read.
     *
     * @throws RemoteImageError on any failure; never one that carries the URL or its host.
     */
    suspend fun downloadImage(url: String, target: File) {
        val httpUrl = url.toHttpUrlOrNull()?.upgradedToHttps()
            ?: throw RemoteImageError.Source(RemoteImageError.Reason.INVALID_URL)
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "image/*")
            // The app's own User-Agent, as its Proton API calls send: some hosts (Wikimedia) reject
            // a generic HTTP client's.
            .header("User-Agent", apiClient.userAgent)
            .build()
        val call = client.newCall(request)
        coroutineScope {
            // Started undispatched, so it is waiting before the call starts; cancelling a call only
            // closes its sockets, which is safe from any thread.
            val canceller = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    val response = try {
                        call.execute()
                    } catch (e: IOException) {
                        throw RemoteImageRoute.SOURCE.toRemoteImageError(e)
                    }
                    response.use { response.writeImageTo(target) }
                }
            } finally {
                canceller.cancel()
            }
        }
    }

    private suspend fun Response.writeImageTo(target: File) {
        if (!isSuccessful) {
            throw RemoteImageError.Http(code)
        }
        val responseBody = body ?: throw RemoteImageError.Source(RemoteImageError.Reason.MALFORMED_RESPONSE)
        responseBody.writeImageTo(target, RemoteImageRoute.SOURCE, configurationProvider.maxMarkdownRemoteImageSize)
    }

    private fun HttpUrl.upgradedToHttps(): HttpUrl = if (scheme == HTTP) {
        newBuilder().scheme(HTTPS).build()
    } else {
        this
    }

    private companion object {
        const val HTTP = "http"
        const val HTTPS = "https"
    }
}
