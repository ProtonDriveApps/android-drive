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

package me.proton.core.drive.user.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.user.domain.entity.QuotaLevel
import me.proton.core.drive.user.domain.repository.QuotaRepository
import javax.inject.Inject

class CancelQuotaMessage @Inject constructor(
    private val getUserMaxSpace: GetUserMaxSpace,
    private val repository: QuotaRepository,
) {
    suspend operator fun invoke(userId: UserId, level: QuotaLevel) = coRunCatchingException {
        repository.insertOrUpdate(userId, level, getUserMaxSpace(userId).getOrThrow().bytes)
    }
}
