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

package me.proton.core.drive.upgrade.hint.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHintSnooze
import me.proton.core.drive.upgrade.hint.domain.repository.UpgradeHintRepository
import javax.inject.Inject

/**
 * "Not now" on the [banner] of the account: for `ConfigurationProvider.upgradeHintSnoozeDuration`
 * from now, only a banner of higher priority is shown, whatever later responses require or suggest.
 * Replaces any earlier snooze. Fails when the snooze cannot be stored.
 */
class SnoozeUpgradeHint(
    private val upgradeHintRepository: UpgradeHintRepository,
    private val clock: () -> TimestampMs
) {

    @Inject
    constructor(upgradeHintRepository: UpgradeHintRepository) : this(upgradeHintRepository, { TimestampMs() })

    suspend operator fun invoke(userId: UserId, banner: UpgradeHintSnooze.Banner): Result<Unit> =
        upgradeHintRepository.setSnooze(userId, UpgradeHintSnooze(banner, clock()))
}
