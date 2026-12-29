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

package me.proton.core.drive.upgrade.hint.domain.extension

import me.proton.core.drive.observability.domain.metrics.UpgradeHintBannerTotal
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHint
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHintSnooze

/** The banner type of this hint in `drive_upgrade_hint_banner_total`, or `null` for no banner. */
internal val UpgradeHint.bannerType: UpgradeHintBannerTotal.Type?
    get() = when (this) {
        is UpgradeHint.Suggested -> UpgradeHintBannerTotal.Type.SDK_VERSION_SUGGESTED
        is UpgradeHint.Required -> UpgradeHintBannerTotal.Type.SDK_VERSION_REQUIRED
        is UpgradeHint.Feature -> UpgradeHintBannerTotal.Type.FEATURE
        UpgradeHint.None -> null
    }

/**
 * The banner "Not now" snoozes for this hint, or `null` when it has none: a required update cannot be
 * snoozed. The one mapping both the snooze and the hint computed during it use.
 */
val UpgradeHint.snoozeBanner: UpgradeHintSnooze.Banner?
    get() = when (this) {
        is UpgradeHint.Suggested -> UpgradeHintSnooze.Banner.SUGGESTED
        is UpgradeHint.Feature -> UpgradeHintSnooze.Banner.FEATURE
        UpgradeHint.None, is UpgradeHint.Required -> null
    }
