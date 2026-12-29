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
package me.proton.core.drive.cryptobase.domain.usecase

import me.proton.core.crypto.common.context.CryptoContext
import me.proton.core.crypto.common.pgp.KeyPacket
import me.proton.core.crypto.common.pgp.SessionKey
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.cryptobase.domain.CryptoScope
import me.proton.core.drive.cryptobase.domain.entity.UnlockedKey
import me.proton.core.drive.cryptobase.domain.extension.withUnlockedKey
import me.proton.core.key.domain.encryptSessionKey
import me.proton.core.key.domain.entity.keyholder.KeyHolder
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

class EncryptSessionKey @Inject constructor(
    private val cryptoContext: CryptoContext,
    private val unlockKey: UnlockKey,
) {
    suspend operator fun invoke(
        encryptKey: KeyHolder,
        sessionKey: SessionKey,
        coroutineContext: CoroutineContext = CryptoScope.EncryptAndDecrypt.coroutineContext,
    ): Result<KeyPacket> = unlockKey(encryptKey, coroutineContext) { key ->
        invoke(key, sessionKey, coroutineContext).getOrThrow()
    }

    suspend operator fun invoke(
        unlockedKey: UnlockedKey,
        sessionKey: SessionKey,
        coroutineContext: CoroutineContext = CryptoScope.EncryptAndDecrypt.coroutineContext,
    ): Result<KeyPacket> = coRunCatchingException(coroutineContext) {
        withUnlockedKey(unlockedKey) { key ->
            key.encryptSessionKey(sessionKey)
        }
    }

    suspend operator fun invoke(
        password: ByteArray,
        sessionKey: SessionKey,
        coroutineContext: CoroutineContext = CryptoScope.EncryptAndDecrypt.coroutineContext,
    ): Result<KeyPacket> = coRunCatchingException(coroutineContext) {
        cryptoContext.pgpCrypto.encryptSessionKeyWithPassword(sessionKey, password)
    }
}
