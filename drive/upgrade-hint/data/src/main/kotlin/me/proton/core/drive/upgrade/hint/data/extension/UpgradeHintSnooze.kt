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

package me.proton.core.drive.upgrade.hint.data.extension

import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHintSnooze

private const val SUGGESTED = "suggested"
private const val FEATURE = "feature"

/** The value stored for this banner: stable, whatever the enum entries are named. */
internal fun UpgradeHintSnooze.Banner.toStoredValue(): String = when (this) {
    UpgradeHintSnooze.Banner.SUGGESTED -> SUGGESTED
    UpgradeHintSnooze.Banner.FEATURE -> FEATURE
}

/** The banner of a stored value, or `null` for a value this app version does not know. */
internal fun String.toUpgradeHintSnoozeBanner(): UpgradeHintSnooze.Banner? = when (this) {
    SUGGESTED -> UpgradeHintSnooze.Banner.SUGGESTED
    FEATURE -> UpgradeHintSnooze.Banner.FEATURE
    else -> null
}
