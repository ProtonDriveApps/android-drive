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

package me.proton.core.drive.remote.image.data.cache

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.provider.StorageLocationProvider
import me.proton.core.drive.base.domain.usecase.Sha256
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import java.io.File
import java.io.IOException
import javax.inject.Inject

/**
 * The per-user cache of images loaded through the proxy or from their source, in
 * `cacheDir/<userId>/markdown-images/<sha256 of the URL, hex>`. The file name reveals nothing
 * about the URL. The folder is removed with the user's cache folder on sign-out and by
 * "Clear local cache".
 */
class RemoteImageCache @Inject constructor(
    private val storageLocationProvider: StorageLocationProvider,
    private val sha256: Sha256,
) {

    suspend fun get(userId: UserId, url: String): File? = withContext(Dispatchers.IO) {
        entry(userId, url).takeIf { file -> file.isFile }
    }

    /**
     * Lets [download] write into a temporary file next to the entry and renames it to the entry
     * only once [download] succeeded, so a failed or cancelled download never leaves an entry or
     * a temporary file behind. A file that cannot be created or renamed fails with [storageError]
     * (by default the proxy route's).
     */
    // The cause would carry a file path; the domain error is all callers need.
    @Suppress("SwallowedException")
    suspend fun put(
        userId: UserId,
        url: String,
        storageError: () -> RemoteImageError = { RemoteImageError.Proxy(RemoteImageError.Reason.STORAGE) },
        download: suspend (File) -> Unit,
    ): File {
        // Set inside the block: `withContext` drops the block's result when the caller is
        // cancelled meanwhile, and the file must still be deleted.
        var temporary: File? = null
        try {
            val (entry, file) = withContext(Dispatchers.IO) {
                val entry = entry(userId, url)
                val file = try {
                    File.createTempFile(entry.name, TEMPORARY_SUFFIX, entry.parentFile)
                } catch (e: IOException) {
                    throw storageError()
                }
                temporary = file
                entry to file
            }
            download(file)
            withContext(Dispatchers.IO) {
                if (!file.renameTo(entry)) {
                    throw storageError()
                }
            }
            return entry
        } finally {
            temporary?.let { file -> withContext(NonCancellable + Dispatchers.IO) { file.delete() } }
        }
    }

    suspend fun remove(userId: UserId, url: String) {
        withContext(Dispatchers.IO) {
            entry(userId, url).delete()
        }
    }

    private suspend fun entry(userId: UserId, url: String): File = File(
        storageLocationProvider.getCacheFolder(userId, FOLDER),
        sha256(url, Sha256.OutputFormat.HEX).getOrThrow(),
    )

    private companion object {
        const val FOLDER = "markdown-images"
        const val TEMPORARY_SUFFIX = ".tmp"
    }
}
