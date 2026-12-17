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

package me.proton.core.drive.backup.domain.usecase

import me.proton.core.drive.backup.domain.entity.BackupFileState
import me.proton.core.drive.backup.domain.repository.BackupFileRepository
import me.proton.core.drive.base.domain.function.pagedKeyList
import me.proton.core.drive.base.domain.log.ItemLifecycle
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FolderId
import javax.inject.Inject

/**
 * Logs the files of [FolderId] queued for backup as cancelled, when the backup of that folder is
 * turned off. Their uploads are cancelled and they are not backed up any more, so they would
 * otherwise never finish.
 */
class FinishEnqueuedFilesAsCancelled @Inject constructor(
    private val repository: BackupFileRepository,
    private val itemLifecycle: ItemLifecycle,
    private val configurationProvider: ConfigurationProvider,
) {
    suspend operator fun invoke(folderId: FolderId) = coRunCatchingException {
        // Only for the lifecycle log, which release builds turn off.
        if (!configurationProvider.itemLifecycleLogEnabled) return@coRunCatchingException
        // Paged by uri, so a file that leaves the queue meanwhile does not shift the next page.
        pagedKeyList<String>(configurationProvider.dbPageSize) { lastUriString, count ->
            repository.getUriStrings(folderId, BackupFileState.ENQUEUED, lastUriString, count)
        }.forEach { uriString ->
            itemLifecycle.finished(
                flow = ItemLifecycle.Flow.BACKUP,
                id = itemLifecycle.backupKey(uriString),
                outcome = ItemLifecycle.Outcome.CANCELLED,
            )
        }
    }
}
