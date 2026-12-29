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

package me.proton.core.drive.documentsprovider.domain.usecase

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.usecase.GetDriveLink
import me.proton.core.drive.link.domain.entity.FileId
import javax.inject.Inject
import me.proton.core.drive.drivelink.crypto.domain.usecase.GetContentDigest as GetDriveLinkContentDigest

class GetContentDigestLegacy @Inject constructor(
    private val getDriveLink: GetDriveLink,
    private val getDriveLinkContentDigest: GetDriveLinkContentDigest,
    private val getContentDigestFromFile: GetContentDigestFromFile,
) {
    suspend operator fun invoke(
        fileId: FileId,
        fallbackToRecalculateFromFile: Boolean = false,
    ): Result<String> = coRunCatchingException {
        invoke(
            driveLink = getDriveLink(fileId = fileId).toResult().getOrThrow(),
            fallbackToRecalculateFromFile = fallbackToRecalculateFromFile,
        ).getOrThrow()
    }

    suspend operator fun invoke(
        driveLink: DriveLink.File,
        fallbackToRecalculateFromFile: Boolean = false,
    ): Result<String> = coRunCatchingException {
        getDriveLinkContentDigest(driveLink)
            .recoverCatching {
                if (fallbackToRecalculateFromFile) {
                    getContentDigestFromFile(driveLink.id).getOrThrow()
                } else {
                    throw it
                }
            }
            .getOrThrow()
    }
}
