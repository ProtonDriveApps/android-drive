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

package me.proton.core.drive.pending.upload.data.handler

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import me.proton.core.account.domain.entity.AccountState
import me.proton.core.accountmanager.domain.AccountManager
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.linkupload.domain.entity.UploadFileLink
import me.proton.core.drive.linkupload.domain.extension.parentLinkId
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.pending.upload.domain.usecase.AdoptLegacyCopy
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import javax.inject.Inject

class LegacyCopySourceHandler @Inject constructor(
    private val adoptLegacyCopy: AdoptLegacyCopy,
    private val repository: PendingUploadRepository,
    private val accountManager: AccountManager
) : UploadSourceHandler {

    override suspend fun onUploadFinished(
        userId: UserId,
        uriString: String,
        result: UploadSourceResult
    ) {
        when (result) {
            is UploadSourceResult.Succeeded -> Unit
            is UploadSourceResult.Failed ->
                adopt(userId, uriString, result.uploadFileLink, PendingUpload.Outcome.FAILED, result.reason)
            is UploadSourceResult.Cancelled ->
                adopt(userId, uriString, result.uploadFileLink, PendingUpload.Outcome.CANCELLED, null)
        }
    }

    private suspend fun adopt(
        userId: UserId,
        uriString: String,
        uploadFileLink: UploadFileLink?,
        outcome: PendingUpload.Outcome,
        reason: Event.Upload.Reason?
    ) {
        val legacyUpload = uploadFileLink?.takeIf { upload -> upload.shouldDeleteSourceUri } ?: return
        withContext(NonCancellable) {
            if (isBeingRemoved(userId)) return@withContext
            val pendingUpload = adoptLegacyCopy(
                userId = userId,
                uriString = uriString,
                name = legacyUpload.name,
                destination = legacyUpload.parentLinkId
            ).getOrThrow() ?: return@withContext
            repository.setOutcome(userId, listOf(pendingUpload.id), outcome, reason)
        }
    }

    private suspend fun isBeingRemoved(userId: UserId): Boolean {
        val state = accountManager.getAccount(userId).first()?.state
        return state == null || state == AccountState.Removed
    }
}
