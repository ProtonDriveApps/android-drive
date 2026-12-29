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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.provider.BuildConfigFieldsProvider
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidUpgradeHintsDisabled
import me.proton.core.drive.feature.flag.domain.extension.on
import me.proton.core.drive.feature.flag.domain.usecase.GetFeatureFlagFlow
import me.proton.core.drive.upgrade.hint.domain.entity.FeatureRequirements
import me.proton.core.drive.upgrade.hint.domain.entity.PlatformRequirements
import me.proton.core.drive.upgrade.hint.domain.entity.PlatformVersion
import me.proton.core.drive.upgrade.hint.domain.entity.SUPPORTED_FEATURES
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHint
import me.proton.core.drive.upgrade.hint.domain.entity.UpgradeHintSnooze
import me.proton.core.drive.upgrade.hint.domain.extension.snoozeBanner
import me.proton.core.drive.upgrade.hint.domain.repository.FeatureRequirementsRepository
import me.proton.core.drive.upgrade.hint.domain.repository.PlatformRequirementsRepository
import me.proton.core.drive.upgrade.hint.domain.repository.UpgradeHintRepository
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * Compares the requirements of this app session with the Drive SDK version the app is built with
 * and with the features it supports. A required update takes precedence over unsupported features,
 * and those over a suggested update. While the user's last snooze runs, the hint is shown only when
 * it is of higher priority than the snoozed banner; a required update always is. The snooze is
 * checked against the clock whenever the hint is computed (when collection starts, and when the
 * requirements, the snooze or the kill switch change), not when the snooze ends: a collection that
 * outlasts the snooze keeps the hint hidden until one of those happens.
 */
class GetUpgradeHint(
    private val platformRequirementsRepository: PlatformRequirementsRepository,
    private val featureRequirementsRepository: FeatureRequirementsRepository,
    private val upgradeHintRepository: UpgradeHintRepository,
    private val getFeatureFlagFlow: GetFeatureFlagFlow,
    private val buildConfigFieldsProvider: BuildConfigFieldsProvider,
    private val configurationProvider: ConfigurationProvider,
    private val supportedFeatures: FeatureRequirements,
    private val clock: () -> TimestampMs
) {

    @Inject
    constructor(
        platformRequirementsRepository: PlatformRequirementsRepository,
        featureRequirementsRepository: FeatureRequirementsRepository,
        upgradeHintRepository: UpgradeHintRepository,
        getFeatureFlagFlow: GetFeatureFlagFlow,
        buildConfigFieldsProvider: BuildConfigFieldsProvider,
        configurationProvider: ConfigurationProvider
    ) : this(
        platformRequirementsRepository,
        featureRequirementsRepository,
        upgradeHintRepository,
        getFeatureFlagFlow,
        buildConfigFieldsProvider,
        configurationProvider,
        SUPPORTED_FEATURES,
        { TimestampMs() }
    )

    operator fun invoke(userId: UserId): Flow<UpgradeHint> {
        val sdkVersion = PlatformVersion.parse(buildConfigFieldsProvider.buildConfigFields.sdkVersionName)
            ?: return flowOf(UpgradeHint.None)
        return combine(
            // No placeholder NOT_FOUND before the stored state: for a kill switch it would let the
            // hint through while the switch may be on.
            getFeatureFlagFlow(driveAndroidUpgradeHintsDisabled(userId), emitNotFoundInitially = false),
            platformRequirementsRepository.getPlatformRequirements(),
            featureRequirementsRepository.getRequiredFeatures(),
            upgradeHintRepository.getSnooze(userId)
        ) { killSwitch, platformRequirements, requiredFeatures, snooze ->
            if (killSwitch.on) {
                UpgradeHint.None
            } else {
                toUpgradeHint(
                    platformRequirements = platformRequirements,
                    sdkVersion = sdkVersion,
                    unsupportedFeatures = requiredFeatures - supportedFeatures
                ).unlessSnoozed(snooze)
            }
        }.distinctUntilChanged()
    }

    /**
     * Whether this snooze still runs. A snooze time after now (the clock was set back) counts as
     * ended, so the hint is never hidden for longer than the snooze duration.
     */
    private fun UpgradeHintSnooze.isRunning(): Boolean {
        val elapsed = (clock().value - snoozedAt.value).milliseconds
        return !elapsed.isNegative() && elapsed < configurationProvider.upgradeHintSnoozeDuration
    }

    /**
     * None while a running [snooze] hid a banner of the same or higher priority than this hint's;
     * otherwise this hint. A required update has no "Not now", so no snooze hides it.
     */
    private fun UpgradeHint.unlessSnoozed(snooze: UpgradeHintSnooze?): UpgradeHint {
        val banner = snoozeBanner
        val hidden = banner != null && snooze != null && snooze.isRunning() && banner <= snooze.banner
        return if (hidden) UpgradeHint.None else this
    }

    private fun toUpgradeHint(
        platformRequirements: PlatformRequirements,
        sdkVersion: PlatformVersion,
        unsupportedFeatures: FeatureRequirements
    ): UpgradeHint {
        val required = platformRequirements.required
        val suggested = platformRequirements.suggested
        return when {
            required != null && sdkVersion < required -> UpgradeHint.Required(required)
            !unsupportedFeatures.isEmpty -> UpgradeHint.Feature(unsupportedFeatures)
            suggested != null && sdkVersion < suggested -> UpgradeHint.Suggested(suggested)
            else -> UpgradeHint.None
        }
    }
}
