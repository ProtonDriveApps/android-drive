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

import me.proton.core.drive.observability.domain.metrics.UpgradeHintBannerTotal
import me.proton.core.drive.observability.domain.usecase.EnqueueObservabilityEvent
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHint
import me.proton.core.drive.upgrade.hint.domain.extension.bannerType
import javax.inject.Inject

/**
 * Counts a "Not now" that took effect on the banner of an [UpgradeHint] as dismissed in
 * `drive_upgrade_hint_banner_total`.
 */
class ReportUpgradeHintBannerDismissed @Inject constructor(
    private val enqueueObservabilityEvent: EnqueueObservabilityEvent
) {

    suspend operator fun invoke(upgradeHint: UpgradeHint) {
        val type = upgradeHint.bannerType
        if (type != null) {
            enqueueObservabilityEvent(
                UpgradeHintBannerTotal(
                    Labels = UpgradeHintBannerTotal.LabelsData(
                        type = type,
                        action = UpgradeHintBannerTotal.Action.DISMISSED
                    )
                )
            )
        }
    }
}
