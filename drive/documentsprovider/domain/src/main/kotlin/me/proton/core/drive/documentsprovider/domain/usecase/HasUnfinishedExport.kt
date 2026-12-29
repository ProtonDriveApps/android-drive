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

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.documentsprovider.domain.manager.ExportWorkManager
import javax.inject.Inject

/** Whether an export of the user is enqueued, running, or waiting to be run again after a stop. */
class HasUnfinishedExport @Inject constructor(
    private val exportWorkManager: ExportWorkManager
) {
    suspend operator fun invoke(userId: UserId): Result<Boolean> = exportWorkManager.hasUnfinishedExport(userId)
}
