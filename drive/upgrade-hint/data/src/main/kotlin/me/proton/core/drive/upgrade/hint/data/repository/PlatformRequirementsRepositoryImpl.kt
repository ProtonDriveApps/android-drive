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
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.upgrade.hint.domain.entity.PlatformRequirements
import me.proton.core.drive.upgrade.hint.domain.repository.PlatformRequirementsRepository
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlatformRequirementsRepositoryImpl @Inject constructor() : PlatformRequirementsRepository {

    private val platformRequirements = MutableStateFlow(PlatformRequirements.NONE)

    override fun getPlatformRequirements(): Flow<PlatformRequirements> = platformRequirements.asStateFlow()

    override fun addPlatformRequirements(platformRequirements: PlatformRequirements) {
        while (true) {
            val current = this.platformRequirements.value
            val highest = current.highest(platformRequirements)
            if (highest == current) return
            if (this.platformRequirements.compareAndSet(current, highest)) {
                // Versions only: they are the same for every user of a build.
                CoreLogger.i(
                    LogTag.UPGRADE_HINT,
                    "Platform requirements: suggested=${highest.suggested}, required=${highest.required}"
                )
                return
            }
        }
    }
}
