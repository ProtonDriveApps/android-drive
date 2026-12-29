/*
 * Copyright (c) 2026 Proton AG.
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

import androidx.core.net.toFile
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.last
import me.proton.core.drive.base.domain.entity.FileTypeCategory
import me.proton.core.drive.base.domain.entity.toFileTypeCategory
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.domain.usecase.GetFile
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.PhotoTag
import me.proton.core.drive.link.domain.usecase.GetFileInfo
import me.proton.core.drive.photo.domain.provider.TagsProvider
import me.proton.core.drive.upload.domain.resolver.UriResolver
import javax.inject.Inject

class ExifTagsProvider @Inject internal constructor(
    private val uriResolver: UriResolver,
    private val getFileInfo: GetFileInfo,
    private val getFile: GetFile,
) : TagsProvider {

    override suspend fun invoke(uriString: String): List<PhotoTag> = coRunCatchingException(Dispatchers.IO) {
        val mimeType = uriResolver.getMimeType(uriString)
        uriResolver.useInputStream(uriString) { inputStream ->
            ExifInterface(inputStream).toPhotoTags(mimeType?.toFileTypeCategory())
        }
    }.getOrNull(LogTag.PHOTO, "Failed to get PhotoTag list from uriString: $uriString").orEmpty()

    // A failed file info read fails the migration step instead of recording the photo without tags.
    override suspend fun invoke(fileId: FileId): List<PhotoTag> {
        val fileInfo = checkNotNull(getFileInfo(fileId).getOrThrow()) { "File not found" }
        return coRunCatchingException(Dispatchers.IO) {
            val state = getFile(fileInfo.revisionContext).last()
            val fileUri = (state as? GetFile.State.Ready)?.uri
            fileUri?.toFile()?.inputStream()?.use { fileInputStream ->
                ExifInterface(fileInputStream).toPhotoTags(fileInfo.mimeType.toFileTypeCategory())
            }
        }.getOrNull(LogTag.PHOTO, "Failed to get PhotoTag list for fileId: ${fileId.id.logId()}").orEmpty()
    }

    private fun ExifInterface.toPhotoTags(fileTypeCategory: FileTypeCategory? = null): List<PhotoTag> =
        listOfNotNull(
            takeIf { isSelfie }?.let { PhotoTag.Selfies },
            takeIf { fileTypeCategory == FileTypeCategory.Image && isPortrait }?.let { PhotoTag.Portraits }
        )

    private val ExifInterface.isSelfie: Boolean get() = getAttribute(ExifInterface.TAG_LENS_MODEL)
        ?.contains("front", ignoreCase = true) == true

    private val ExifInterface.isPortrait: Boolean get() = getAttribute(ExifInterface.TAG_CUSTOM_RENDERED)
        ?.toInt() == 7
}
