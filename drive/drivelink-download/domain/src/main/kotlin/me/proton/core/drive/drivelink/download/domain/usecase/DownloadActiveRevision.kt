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
package me.proton.core.drive.drivelink.download.domain.usecase

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatching
import me.proton.core.drive.drivelink.domain.usecase.GetDriveLink
import me.proton.core.drive.drivelink.download.domain.entity.NetworkType
import me.proton.core.drive.drivelink.download.domain.extension.revisionContext
import me.proton.core.drive.link.domain.entity.FileId
import javax.inject.Inject

/** Queues the download of the file's active revision, as cached locally. */
class DownloadActiveRevision @Inject constructor(
    private val getDriveLink: GetDriveLink,
    private val download: Download,
) {
    suspend operator fun invoke(
        fileId: FileId,
        retryable: Boolean,
        networkType: NetworkType,
    ): Result<Unit> = coRunCatching {
        download(
            nodeContext = getDriveLink(fileId).toResult().getOrThrow().revisionContext,
            retryable = retryable,
            networkType = networkType,
        ).getOrThrow()
    }
}
