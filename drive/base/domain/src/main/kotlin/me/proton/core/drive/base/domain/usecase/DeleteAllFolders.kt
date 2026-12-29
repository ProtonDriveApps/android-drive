/*
 * Copyright (c) 2021-2023 Proton AG.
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

import me.proton.core.domain.entity.UserId
import javax.inject.Inject

class DeleteAllFolders @Inject constructor(
    private val getCacheFolder: GetCacheFolder,
    private val getPermanentFolder: GetPermanentFolder,
    private val getCacheTempFolder: GetCacheTempFolder,
    private val getPermanentTempFolder: GetPermanentTempFolder,
    private val getPendingUploadFolder: GetPendingUploadFolder,
) {
    suspend operator fun invoke(userId: UserId) {
        getPermanentFolder(userId).deleteRecursively()
        val pendingUploadFolder = getPendingUploadFolder(userId).absoluteFile
        getPermanentTempFolder(userId).listFiles().orEmpty()
            .filterNot { file -> file.absoluteFile == pendingUploadFolder }
            .forEach { file -> file.deleteRecursively() }
        getCacheFolder(userId).deleteRecursively()
        getCacheTempFolder(userId).deleteRecursively()
    }
}
