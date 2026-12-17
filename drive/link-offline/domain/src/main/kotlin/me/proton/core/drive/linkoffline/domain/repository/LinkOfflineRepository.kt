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
package me.proton.core.drive.linkoffline.domain.repository

import me.proton.core.domain.entity.UserId
import me.proton.drive.sdk.entity.NodeUid

interface LinkOfflineRepository {

    /**
     * Check if given node is marked as offline
     */
    suspend fun isMarkedOffline(userId: UserId, nodeUid: NodeUid): Boolean

    /**
     * Check if any from the given node set is marked as offline
     */
    suspend fun isAnyMarkedOffline(userId: UserId, nodeUids: Set<NodeUid>): Boolean

    /**
     * Mark given node as offline
     */
    suspend fun addOffline(userId: UserId, nodeUid: NodeUid)

    /**
     * Unmarked given node as offline
     */
    suspend fun removeOffline(userId: UserId, nodeUid: NodeUid)

    suspend fun removeOffline(userId: UserId, nodeUids: List<NodeUid>)

    /**
     * Check if given file is part of an offline album
     */
    suspend fun isPartOfAnOfflineAlbum(userId: UserId, nodeUid: NodeUid): Boolean
}
