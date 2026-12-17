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

package me.proton.core.drive.remote.image.data.repository

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.remote.image.data.api.ImageProxyApiDataSource
import me.proton.core.drive.remote.image.data.cache.RemoteImageCache
import me.proton.core.drive.remote.image.data.source.SourceImageDataSource
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import me.proton.core.drive.remote.image.domain.repository.RemoteImageRepository
import java.io.File
import javax.inject.Inject

class RemoteImageRepositoryImpl @Inject constructor(
    private val cache: RemoteImageCache,
    private val imageProxyApiDataSource: ImageProxyApiDataSource,
    private val sourceImageDataSource: SourceImageDataSource,
) : RemoteImageRepository {

    override suspend fun getCachedImage(userId: UserId, url: String): File? = cache.get(userId, url)

    override suspend fun fetchImageFromProxy(userId: UserId, url: String): File = cache.put(userId, url) { temporary ->
        imageProxyApiDataSource.downloadImage(userId, url, temporary)
    }

    override suspend fun fetchImageFromSource(userId: UserId, url: String): File = cache.put(
        userId = userId,
        url = url,
        storageError = { RemoteImageError.Source(RemoteImageError.Reason.STORAGE) },
    ) { temporary ->
        sourceImageDataSource.downloadImage(url, temporary)
    }

    override suspend fun removeCachedImage(userId: UserId, url: String) = cache.remove(userId, url)
}
