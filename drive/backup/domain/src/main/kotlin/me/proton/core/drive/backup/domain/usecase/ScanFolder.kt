/*
 * Copyright (c) 2023-2024 Proton AG.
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

import me.proton.core.crypto.common.pgp.hmacSha256
import me.proton.core.drive.backup.domain.entity.BackupFolder
import me.proton.core.drive.backup.domain.repository.ScanFolderRepository
import me.proton.core.drive.base.domain.entity.TimestampS
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.crypto.domain.usecase.base.UseHashKey
import javax.inject.Inject

class ScanFolder @Inject constructor(
    private val scanFolder: ScanFolderRepository,
    private val setFiles: SetFiles,
    private val updateFolder: UpdateFolder,
    private val useHashKey: UseHashKey,
) {
    suspend operator fun invoke(
        backupFolder: BackupFolder,
        uploadPriority: Long,
    ) = coRunCatchingException {
        val files = useHashKey(backupFolder.folderId) { hashKey ->
            scanFolder(backupFolder).map { backupFile ->
                backupFile.copy(
                    hash = hashKey.hmacSha256(backupFile.name),
                    uploadPriority = uploadPriority,
                )
            }
        }.getOrThrow()
        setFiles(files).getOrThrow()
        if (files.isNotEmpty()) {
            updateFolder(
                backupFolder.copy(
                    updateTime = files.maxOf { media -> media.date },
                    syncTime = TimestampS(),
                )
            ).getOrThrow()
        }
        files
    }
}
