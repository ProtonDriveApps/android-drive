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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.upgrade.hint.domain.entity.FeatureRequirements
import me.proton.core.drive.upgrade.hint.domain.repository.FeatureRequirementsRepository
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FeatureRequirementsRepositoryImpl @Inject constructor() : FeatureRequirementsRepository {

    private val requiredFeatures = MutableStateFlow(FeatureRequirements.NONE)

    override fun getRequiredFeatures(): Flow<FeatureRequirements> = requiredFeatures.asStateFlow()

    override fun addRequiredFeatures(featureRequirements: FeatureRequirements) {
        val previous = requiredFeatures.getAndUpdate { current -> current + featureRequirements }
        val added = featureRequirements - previous
        if (!added.isEmpty) {
            // Feature bit numbers only: they name no user data.
            CoreLogger.i(LogTag.UPGRADE_HINT, "Required features added: drive=${added.drive}")
        }
    }
}
