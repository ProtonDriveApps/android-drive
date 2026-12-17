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
package me.proton.core.drive.drivelink.domain.usecase

import me.proton.core.drive.base.domain.extension.extensionOrEmpty
import me.proton.core.drive.base.domain.provider.MimeTypeProvider
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.isNameEncrypted
import me.proton.core.util.kotlin.takeIfNotBlank
import javax.inject.Inject

/**
 * The mime type Android maps a file name's extension to, for a file whose stored mime type Android
 * does not know as stored, such as an alias, a type with parameters or an uppercase spelling set by
 * another client. Apps that open it can be offered next to the apps for the stored type, which
 * intent filters only match exactly. Null when the stored type is blank (the extension's type is
 * then the file's type, see [GetMimeType]) or known to Android as stored, and when the name is not
 * decrypted or has no extension Android knows.
 */
class GetAlternativeMimeType @Inject constructor(
    private val mimeTypeProvider: MimeTypeProvider,
) {
    suspend operator fun invoke(driveLink: DriveLink.File): String? {
        val mimeType = driveLink.mimeType
        if (mimeType.isBlank() || isKnownAsStored(mimeType)) return null
        return driveLink.name
            .takeUnless { driveLink.isNameEncrypted }
            ?.extensionOrEmpty
            ?.takeIfNotBlank()
            ?.let { extension -> mimeTypeProvider.getMimeTypeFromExtension(extension) }
            ?.takeIfNotBlank()
    }

    /**
     * Android's table ignores case, but intent filters compare mime types case-sensitively, and the
     * types apps declare are lowercase: a type in another spelling matches none of them.
     */
    private suspend fun isKnownAsStored(mimeType: String): Boolean =
        mimeType == mimeType.lowercase() && mimeTypeProvider.hasMimeType(mimeType)
}
