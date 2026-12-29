/*
 * Copyright (c) 2021-2024 Proton AG.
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
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.cryptobase.domain.usecase.DecryptNestedPrivateKey
import me.proton.core.drive.key.domain.entity.Key
import me.proton.core.drive.key.domain.entity.NodeKey
import me.proton.core.drive.key.domain.exception.BuildNodeKeyException
import me.proton.core.drive.key.domain.extension.keyHolder
import me.proton.core.drive.key.domain.extension.keyId
import me.proton.core.drive.key.domain.extension.nestedPrivateKey
import me.proton.core.drive.key.domain.repository.KeyRepository
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.linknode.domain.extension.withAncestorsFromRoot
import me.proton.core.drive.linknode.domain.usecase.GetLinkNode
import javax.inject.Inject

class BuildNodeKey @Inject constructor(
    private val getLinkNode: GetLinkNode,
    private val getShareKey: GetShareKey,
    private val keyRepository: KeyRepository,
    private val decryptNestedPrivateKey: DecryptNestedPrivateKey,
    private val getPublicAddressKeys: GetPublicAddressKeys,
) {
    suspend operator fun invoke(link: Link): Result<Key.Node> = coRunCatchingException {
        var key: Key.Node? = null
        var failure: BuildNodeKeyException? = null
        var depth = 0
        getLinkNode(link.id).toResult().getOrThrow().withAncestorsFromRoot { ancestor ->
            val cachedKey = keyRepository.getKey(ancestor.id.userId, ancestor.keyId) as? Key.Node
            if (cachedKey != null) {
                key = cachedKey
                failure = null
            } else {
                // Only a cached key below the failed ancestor can recover, building from nothing would bury the cause
                failure?.let { throw it }
                key = buildKey(key, ancestor).getOrElse { error ->
                    failure = BuildNodeKeyException(
                        linkId = link.id,
                        failedLinkId = ancestor.id,
                        depth = depth,
                        cause = error,
                    )
                    null
                }
            }
            depth++
        }
        failure?.let { throw it }
        key ?: error("Key is null after building process")
    }

    private suspend fun buildKey(parentKey: Key?, link: Link): Result<Key.Node> =
        if (parentKey != null) buildNodeKey(parentKey, link)
        else buildRootNodeKey(link)

    private suspend fun buildNodeKey(parentKey: Key, link: Link): Result<Key.Node> = coRunCatchingException {
        NodeKey(
            key = decryptNestedPrivateKey(
                decryptKey = parentKey.keyHolder,
                key = link.nestedPrivateKey,
                verifySignatureKey = if (link.signatureEmail.isEmpty()) {
                    parentKey.keyHolder
                } else {
                    getPublicAddressKeys(
                        userId = link.id.userId,
                        email = link.signatureEmail,
                    ).getOrThrow().keyHolder
                },
                allowCompromisedVerificationKeys = true,
            ).getOrThrow(),
            parent = parentKey,
        )
    }

    private suspend fun buildRootNodeKey(link: Link): Result<Key.Node> = coRunCatchingException {
        require(link.parentId == null) { "This method can be used only on root link" }
        buildNodeKey(
            getShareKey(link.id.shareId).getOrThrow(),
            link,
        ).getOrThrow()
    }
}
