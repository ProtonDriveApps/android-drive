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

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.domain.entity.NetworkType
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.usecase.GetFileInfo
import javax.inject.Inject

/** Queues the download of the file's active revision as [GetFileInfo] reports it. */
class DownloadActiveRevision @Inject constructor(
    private val getFileInfo: GetFileInfo,
    private val download: Download,
) {
    suspend operator fun invoke(
        fileId: FileId,
        retryable: Boolean,
        networkType: NetworkType,
    ): Result<Unit> = coRunCatchingException {
        download(
            nodeContext = checkNotNull(getFileInfo(fileId).getOrThrow()) { "File not found" }.revisionContext,
            retryable = retryable,
            networkType = networkType,
        ).getOrThrow()
    }
}
