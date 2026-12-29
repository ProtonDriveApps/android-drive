/*
 * Copyright (c) 2022-2023 Proton AG.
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
package me.proton.core.drive.linkoffline.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.linkoffline.domain.repository.LinkOfflineRepository
import me.proton.drive.sdk.entity.NodeUid
import javax.inject.Inject

class RemoveOffline @Inject constructor(
    private val repository: LinkOfflineRepository,
) {
    suspend operator fun invoke(userId: UserId, nodeUid: NodeUid) =
        repository.removeOffline(userId, nodeUid)

    suspend operator fun invoke(userId: UserId, nodeUids: List<NodeUid>): Result<Unit> = coRunCatchingException {
        repository.removeOffline(userId, nodeUids)
    }
}
