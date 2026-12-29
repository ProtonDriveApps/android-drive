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

package me.proton.core.drive.link.domain.usecase

import me.proton.core.drive.base.domain.api.ProtonApiCode.NOT_EXISTS
import me.proton.core.drive.base.domain.extension.hasThrowableOrCauseProtonErrorCode
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FileInfo
import javax.inject.Inject

class GetFileInfoLegacy @Inject constructor(
    private val getLink: GetLink,
    private val getRevisionContext: GetRevisionContext,
) {
    suspend operator fun invoke(fileId: FileId): Result<FileInfo?> = coRunCatchingException {
        val link = getLink(fileId).toResult().getOrElse { error ->
            if (error.hasThrowableOrCauseProtonErrorCode(NOT_EXISTS)) return@coRunCatchingException null
            throw error
        }
        FileInfo(
            mimeType = link.mimeType,
            revisionContext = getRevisionContext(fileId, link.activeRevisionId).getOrThrow(),
        )
    }
}
