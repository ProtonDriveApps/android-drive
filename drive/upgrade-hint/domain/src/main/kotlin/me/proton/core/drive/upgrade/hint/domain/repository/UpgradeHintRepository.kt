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

package me.proton.core.drive.upgrade.hint.domain.repository

import kotlinx.coroutines.flow.Flow
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHintSnooze

/** The user's last "Not now" on an update banner, per account. */
interface UpgradeHintRepository {

    /** Emits null when the user never snoozed a banner or the stored snooze cannot be read. */
    fun getSnooze(userId: UserId): Flow<UpgradeHintSnooze?>

    /** Replaces the stored snooze. Fails when the snooze cannot be stored. */
    suspend fun setSnooze(userId: UserId, snooze: UpgradeHintSnooze): Result<Unit>
}
