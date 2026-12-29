/*
 * Copyright (c) 2024 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.TimestampS
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.ratingAndroidDrive
import me.proton.core.drive.feature.flag.domain.repository.FeatureFlagRepository
import me.proton.drive.android.settings.domain.UiSettingsRepository
import javax.inject.Inject

class MarkRatingBoosterAsShown @Inject constructor(
    private val uiSettingsRepository: UiSettingsRepository,
    private val featureFlagRepository: FeatureFlagRepository,
) {
    suspend operator fun invoke(
        timestamp: TimestampS = TimestampS(),
        userId: UserId
    ): Result<Unit> =
        coRunCatchingException {
            uiSettingsRepository.updateRatingBoosterShown(timestamp)
            featureFlagRepository.update(
                featureFlagId = ratingAndroidDrive(userId),
                value = false,
            ).getOrThrow()
        }
}
