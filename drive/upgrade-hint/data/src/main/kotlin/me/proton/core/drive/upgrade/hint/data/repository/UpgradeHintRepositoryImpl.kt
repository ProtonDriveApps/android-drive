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

package me.proton.core.drive.upgrade.hint.data.repository

import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.datastore.GetUserDataStore
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.upgrade.hint.data.extension.toStoredValue
import me.proton.core.drive.upgrade.hint.data.extension.toUpgradeHintSnoozeBanner
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHintSnooze
import me.proton.core.drive.upgrade.hint.domain.repository.UpgradeHintRepository
import me.proton.core.util.kotlin.CoreLogger
import java.io.IOException
import javax.inject.Inject

/**
 * Keeps the user's last "Not now" in the user's DataStore: when it was tapped, in milliseconds since
 * the epoch, and which banner it hid, as a stable value that does not follow the enum's names. A
 * failure to read or store it is logged: a snooze that cannot be read, or is incomplete or unknown,
 * counts as none, and a snooze that cannot be stored is returned to the caller as a failure.
 */
class UpgradeHintRepositoryImpl @Inject constructor(
    private val getUserDataStore: GetUserDataStore
) : UpgradeHintRepository {

    override fun getSnooze(userId: UserId): Flow<UpgradeHintSnooze?> = flow {
        emitAll(
            getUserDataStore(userId).data.map { preferences ->
                val snoozedAt = preferences[GetUserDataStore.Keys.upgradeHintSnoozedAt]
                val banner = preferences[GetUserDataStore.Keys.upgradeHintSnoozedBanner]?.toUpgradeHintSnoozeBanner()
                if (snoozedAt != null && banner != null) UpgradeHintSnooze(banner, TimestampMs(snoozedAt)) else null
            }
        )
    }.catch { error ->
        if (error !is IOException) throw error
        CoreLogger.w(LogTag.UPGRADE_HINT, "Could not read the upgrade hint snooze: ${error.javaClass.simpleName}")
        emit(null)
    }.distinctUntilChanged()

    override suspend fun setSnooze(userId: UserId, snooze: UpgradeHintSnooze): Result<Unit> =
        coRunCatchingException<Unit> {
            getUserDataStore(userId).edit { preferences ->
                preferences[GetUserDataStore.Keys.upgradeHintSnoozedAt] = snooze.snoozedAt.value
                preferences[GetUserDataStore.Keys.upgradeHintSnoozedBanner] = snooze.banner.toStoredValue()
            }
        }.onFailure { error ->
            CoreLogger.w(
                LogTag.UPGRADE_HINT,
                "Could not store the upgrade hint snooze: ${error.javaClass.simpleName}"
            )
        }
}
