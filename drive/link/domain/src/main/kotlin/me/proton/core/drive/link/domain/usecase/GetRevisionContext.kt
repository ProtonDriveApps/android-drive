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

import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.revisionUid
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.share.domain.usecase.GetShare
import javax.inject.Inject

/**
 * Resolves the revision context of a [LinkId] from its share, which carries both the volume and the
 * volume type. Bridge for callers that still hold a [LinkId] while storage has moved to node uids.
 */
class GetRevisionContext @Inject constructor(
    private val getShare: GetShare,
) {
    suspend operator fun invoke(
        linkId: LinkId,
        revisionId: String,
    ): Result<RevisionContext> = coRunCatchingException {
        val share = getShare(linkId.shareId).toResult().getOrThrow()
        RevisionContext(
            userId = linkId.userId,
            revisionUid = linkId.revisionUid(share.volumeId, revisionId),
            volumeType = share.volumeType,
        )
    }
}
