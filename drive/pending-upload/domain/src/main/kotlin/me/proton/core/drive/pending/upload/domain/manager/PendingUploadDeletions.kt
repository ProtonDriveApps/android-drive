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

package me.proton.core.drive.pending.upload.domain.manager

import me.proton.core.domain.entity.UserId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PendingUploadDeletions @Inject constructor() {
    private val deleting = mutableMapOf<Key, Int>()

    suspend fun <T> during(userId: UserId, ids: Set<String>, block: suspend () -> T): T {
        val keys = ids.map { id -> Key(userId, id) }
        synchronized(deleting) { keys.forEach { key -> deleting[key] = (deleting[key] ?: 0) + 1 } }
        try {
            return block()
        } finally {
            synchronized(deleting) {
                keys.forEach { key ->
                    val count = deleting.getValue(key) - 1
                    if (count == 0) deleting.remove(key) else deleting[key] = count
                }
            }
        }
    }

    fun isDeleting(userId: UserId, id: String): Boolean = synchronized(deleting) { Key(userId, id) in deleting }

    private data class Key(val userId: UserId, val id: String)
}
