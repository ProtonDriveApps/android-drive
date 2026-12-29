/*
 * Copyright (c) 2022-2023 Proton AG.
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
package me.proton.core.drive.upload.data.resolver

import android.content.ContentResolver.SCHEME_FILE
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.extension.extensionOrEmpty
import me.proton.core.drive.base.domain.extension.size
import me.proton.core.drive.base.domain.provider.MimeTypeProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.upload.domain.resolver.UriResolver
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.coroutines.CoroutineContext

class FileUriResolver(
    private val mimeTypeProvider: MimeTypeProvider,
    private val coroutineContext: CoroutineContext = Dispatchers.IO,
) : UriResolver {
    override val schemes: Set<String> get() = setOf(SCHEME_FILE)

    override suspend fun <T> useInputStream(uriString: String, block: suspend (InputStream) -> T): T? =
       inputStream(uriString)?.use { fileInputStream -> block(fileInputStream) }

    @Suppress("SwallowedException")
    override suspend fun inputStream(
        uriString: String,
    ): InputStream? = uri(uriString).file?.let { file ->
        try {
            file.inputStream()
        } catch (e: FileNotFoundException) {
            throw FileNotFoundException(e.message?.replace(file.path, "file"))
        }
    }

    override suspend fun exists(uriString: String): Boolean = coRunCatchingException(coroutineContext) {
        uri(uriString).file?.exists() ?: false
    }.getOrNull() ?: false

    override suspend fun getName(uriString: String): String? = coRunCatchingException(coroutineContext) {
        uri(uriString).name
    }.getOrNull()

    override suspend fun getSize(uriString: String): Bytes? = coRunCatchingException(coroutineContext) {
        uri(uriString).size
    }.getOrNull()

    override suspend fun getMimeType(uriString: String): String? = coRunCatchingException(coroutineContext) {
        uri(uriString).mimeType()
    }.getOrNull()

    override suspend fun getLastModified(uriString: String): TimestampMs? = coRunCatchingException(coroutineContext) {
        uri(uriString).lastModified
    }.getOrNull()

    override suspend fun getParentName(uriString: String): String? = coRunCatchingException(coroutineContext) {
        uri(uriString).file?.parentFile?.name
    }.getOrNull()

    override suspend fun getUriInfo(uriString: String): UriResolver.UriInfo? =
        coRunCatchingException(coroutineContext) {
            uri(uriString)?.let { uri ->
                UriResolver.UriInfo(
                    name = uri.name,
                    size = uri.size,
                    mimeType = uri.mimeType(),
                    lastModified = uri.lastModified,
                )
            }
        }.getOrNull()

    private fun uri(uriString: String?): Uri? = Uri.parse(uriString).also { uri -> require(uri.scheme == SCHEME_FILE) }
    private val Uri?.name: String? get() = this?.lastPathSegment
    private val Uri?.file: File? get() = this?.path?.let { path -> File(path) }
    private val Uri?.size: Bytes? get() = file?.size
    private suspend fun Uri?.mimeType(): String? = this?.name?.let { name ->
        mimeTypeProvider.getMimeTypeFromExtension(name.extensionOrEmpty) ?: UriResolver.DEFAULT_MIME_TYPE
    }
    private val Uri?.lastModified: TimestampMs? get() = file?.let { file ->
        file.lastModified()
            .takeIf { lastModified -> lastModified >= 0 }
            ?.let { lastModified -> TimestampMs(lastModified) }
    }
}
