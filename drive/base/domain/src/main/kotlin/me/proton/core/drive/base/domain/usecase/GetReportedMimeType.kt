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

import me.proton.core.drive.base.domain.provider.MimeTypeProvider
import javax.inject.Inject

/**
 * The mime type as it may be reported: lowercased when Android knows it, [UNMAPPED] otherwise. Only
 * known mime types are reported, so a report never carries free-form text and its values stay a
 * small, fixed set.
 */
class GetReportedMimeType @Inject constructor(
    private val mimeTypeProvider: MimeTypeProvider,
) {
    suspend operator fun invoke(mimeType: String): String {
        val lowercased = mimeType.lowercase()
        return if (mimeTypeProvider.hasMimeType(lowercased)) lowercased else UNMAPPED
    }

    companion object {
        const val UNMAPPED = "unmapped"
    }
}
