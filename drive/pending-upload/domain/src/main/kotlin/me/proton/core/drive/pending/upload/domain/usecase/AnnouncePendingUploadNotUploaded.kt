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

package me.proton.core.drive.pending.upload.domain.usecase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import me.proton.core.account.domain.entity.AccountState
import me.proton.core.accountmanager.domain.AccountManager
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.announce.event.domain.usecase.AnnounceEvent
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidPendingUploadFailedNotification
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetLocalFeatureFlagFlow
import me.proton.core.drive.pending.upload.domain.entity.PendingFile
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.pending.upload.domain.manager.PendingUploadDeletions
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import javax.inject.Inject

class AnnouncePendingUploadNotUploaded @Inject constructor(
    private val getPendingFileFromUri: GetPendingFileFromUri,
    private val repository: PendingUploadRepository,
    private val pendingUploadDeletions: PendingUploadDeletions,
    private val getLocalFeatureFlagFlow: GetLocalFeatureFlagFlow,
    private val accountManager: AccountManager,
    private val announceEvent: AnnounceEvent,
) {

    suspend operator fun invoke(
        userId: UserId,
        uriString: String,
        outcome: PendingUpload.Outcome,
    ): Result<Unit> = coRunCatchingException {
        if (!isEnabled(userId) || isBeingRemoved(userId)) return@coRunCatchingException
        val pendingFile = getPendingFileFromUri(userId, uriString) ?: return@coRunCatchingException
        if (!pendingFile.isKept()) return@coRunCatchingException
        announceEvent(userId, Event.PendingUpload(pendingFile.id, outcome.toState())).getOrThrow()
    }

    private suspend fun isEnabled(userId: UserId): Boolean =
        getLocalFeatureFlagFlow(driveAndroidPendingUploadFailedNotification(userId)).first().on

    private suspend fun isBeingRemoved(userId: UserId): Boolean {
        val state = accountManager.getAccount(userId).first()?.state
        return state == null || state == AccountState.Removed
    }

    private suspend fun PendingFile.isKept(): Boolean =
        !pendingUploadDeletions.isDeleting(userId, id) &&
            repository.getPendingUpload(userId, id)?.isComplete == true &&
            withContext(Dispatchers.IO) { file.isFile }

    private fun PendingUpload.Outcome.toState(): Event.PendingUpload.State = when (this) {
        PendingUpload.Outcome.FAILED -> Event.PendingUpload.State.FAILED
        PendingUpload.Outcome.CANCELLED -> Event.PendingUpload.State.CANCELLED
    }
}
