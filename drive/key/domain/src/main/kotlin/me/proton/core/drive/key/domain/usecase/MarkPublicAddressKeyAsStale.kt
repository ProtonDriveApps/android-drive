/*
 * Copyright (c) 2024 Proton AG.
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

package me.proton.core.drive.key.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.key.domain.repository.StalePublicAddressKeyRepository
import me.proton.core.key.domain.entity.key.PublicKey
import javax.inject.Inject

class MarkPublicAddressKeyAsStale @Inject constructor(
    private val stalePublicAddressKeyRepository: StalePublicAddressKeyRepository,
) {

    suspend operator fun invoke(userId: UserId, publicKey: PublicKey) = coRunCatchingException {
        stalePublicAddressKeyRepository.getEmails(userId, publicKey.key)
            .forEach { email ->
                coRunCatchingException { stalePublicAddressKeyRepository.markAsStale(userId, email, publicKey.key) }
                    .getOrNull(LogTag.KEY, "Marking key as stale failed")
            }
    }

    suspend operator fun invoke(userId: UserId, publicKeys: List<PublicKey>) = coRunCatchingException {
        publicKeys.forEach { publicKey ->
            invoke(userId, publicKey).getOrThrow()
        }
    }
}
