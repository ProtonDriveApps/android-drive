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

package me.proton.core.drive.base.domain.usecase

import me.proton.core.drive.base.domain.extension.extensionOrEmpty
import me.proton.core.drive.base.domain.provider.MimeTypeProvider
import javax.inject.Inject

/**
 * The extension of a file name as it may be reported: the lowercased extension when Android
 * recognises it, [UNMAPPED] when it does not, and [NONE] when there is no extension or no decrypted
 * name. Only recognised extensions are reported, so parts of a file name never reach a report.
 */
class GetReportedExtension @Inject constructor(
    private val mimeTypeProvider: MimeTypeProvider,
) {
    suspend operator fun invoke(name: String?): String {
        val extension = name?.extensionOrEmpty?.lowercase().orEmpty()
        return when {
            extension.isBlank() -> NONE
            mimeTypeProvider.getMimeTypeFromExtension(extension).isNullOrBlank() -> UNMAPPED
            else -> extension
        }
    }

    companion object {
        const val NONE = "none"
        const val UNMAPPED = "unmapped"
    }
}
