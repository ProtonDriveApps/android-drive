/*
 * Copyright (c) 2025 Proton AG.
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
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.key.domain.extension.keyHolder
import me.proton.core.key.domain.entity.key.KeyId
import me.proton.core.key.domain.extension.primary
import me.proton.core.user.domain.entity.AddressId
import javax.inject.Inject

class GetAddressKeyId @Inject constructor(
    private val getAddressKeys: GetAddressKeys,
) {

    suspend operator fun invoke(
        userId: UserId,
        addressId: AddressId,
    ): Result<KeyId> = coRunCatchingException {
        getAddressKeys(userId, addressId).keyHolder.keys.primary()
            ?.keyId
            ?: error("Primary key not found for given address id")
    }
}
