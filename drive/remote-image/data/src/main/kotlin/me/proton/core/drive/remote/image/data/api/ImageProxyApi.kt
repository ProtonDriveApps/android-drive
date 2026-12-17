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

import me.proton.core.network.data.protonApi.BaseRetrofitApi
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import retrofit2.http.Streaming

/**
 * Proton's image proxy, a Core endpoint that Core Android does not wrap. The path is relative so
 * the request goes through the API host with the session, pinning and alternative routing.
 */
interface ImageProxyApi : BaseRetrofitApi {

    /**
     * Streams the image at [url] (percent-encoded by Retrofit). `no-store` keeps the response out
     * of Core's HTTP cache, which is neither per user nor removed on sign-out.
     */
    @Streaming
    @Headers("Accept: image/*", "Cache-Control: no-store")
    @GET("core/v4/images")
    suspend fun getImage(@Query("Url") url: String): ResponseBody
}
