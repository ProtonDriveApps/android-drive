/*
 * Copyright (c) 2025 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.photos.data.provider

import android.net.Uri
import androidx.core.net.toFile
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.withContext
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.entity.toFileTypeCategory
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.usecase.GetCacheFolder
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.domain.usecase.GetFile
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.PhotoTag
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.domain.usecase.GetFileInfo
import me.proton.core.drive.photo.domain.provider.TagsProvider
import me.proton.core.drive.upload.domain.resolver.UriResolver
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject

class XmpTagsProvider @Inject internal constructor(
    private val uriResolver: UriResolver,
    private val getFileInfo: GetFileInfo,
    private val getFile: GetFile,
    private val parser: XmpTagsMetadataParser,
    private val getCacheFolder: GetCacheFolder,
) : TagsProvider {
    override suspend operator fun invoke(
        uriString: String,
    ): List<PhotoTag> = coRunCatchingException {
        val mimeType = uriResolver.getMimeType(uriString)
        Uri.parse(uriString)
            .takeIf { mimeType?.toFileTypeCategory() == FileTypeCategory.Image }
            ?.let { fileUri -> extractXmp(fileUri) }
            ?.let { xmpData -> parseXmpToPhotoTags(xmpData) }
    }.getOrNull(LogTag.UPLOAD, "Cannot get tags from xmp").orEmpty()

    // A failed file info read fails the migration step instead of recording the photo without tags.
    override suspend operator fun invoke(
        fileId: FileId,
    ): List<PhotoTag> {
        val fileInfo = checkNotNull(getFileInfo(fileId).getOrThrow()) { "File not found" }
        if (fileInfo.mimeType.toFileTypeCategory() != FileTypeCategory.Image) return emptyList()
        return coRunCatchingException {
            val state = getFile(fileInfo.revisionContext).last()
            (state as? GetFile.State.Ready)?.uri
                ?.let { fileUri ->
                    extractXmp(fileUri).also {
                        // delete file in cache folder to avoid filling up the cache during migration
                        coRunCatchingException {
                            fileUri.toFile().takeIf { file ->
                                file.path.startsWith(getCacheFolder(fileId.userId).path)
                            }?.delete()
                        }.onFailure { error ->
                            CoreLogger.w(LogTag.UPLOAD, error, "Cannot delete file $fileUri")
                        }
                    }
                }
                ?.let { xmpData -> parseXmpToPhotoTags(xmpData) }
        }.getOrNull(LogTag.UPLOAD, "Cannot get tags from xmp").orEmpty()
    }

    private suspend fun extractXmp(fileUri: Uri): String? = withContext(Dispatchers.IO) {
        uriResolver.useInputStream(fileUri.toString()) { inputStream ->
            ExifInterface(inputStream).getAttribute(ExifInterface.TAG_XMP)
        }
    }

    private suspend fun parseXmpToPhotoTags(
        xmpData: String,
    ): List<PhotoTag> = parser(xmpData)?.let { metadata ->
        listOfNotNull(
            when {
                metadata.isMotionPhoto -> PhotoTag.MotionPhotos
                metadata.isPanorama -> PhotoTag.Panoramas
                metadata.isPortrait -> PhotoTag.Portraits
                else -> null
            }
        )
    }.orEmpty()
}
