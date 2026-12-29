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

package me.proton.core.drive.upgrade.hint.data.interceptor

import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.upgrade.hint.data.header.FeatureRequirementsHeader
import me.proton.core.drive.upgrade.hint.data.header.PlatformRequirementsHeader
import me.proton.core.drive.upgrade.hint.domain.entity.FeatureRequirements
import me.proton.core.drive.upgrade.hint.domain.entity.PlatformRequirements
import me.proton.core.drive.upgrade.hint.domain.entity.PlatformVersion
import me.proton.core.drive.upgrade.hint.domain.repository.FeatureRequirementsRepository
import me.proton.core.drive.upgrade.hint.domain.repository.PlatformRequirementsRepository
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * Reads the platform requirements and the required features from every Proton API response, Drive
 * SDK requests included, as they all go through Core's OkHttp client. Only the headers are read,
 * whatever the status: the response and its body are returned untouched.
 *
 * Debug and alpha builds can simulate the requirements: each response then also carries the ones
 * the debug settings turn on, as the headers would.
 */
class RequirementsInterceptor @Inject constructor(
    private val platformRequirementsRepository: PlatformRequirementsRepository,
    private val featureRequirementsRepository: FeatureRequirementsRepository,
    private val configurationProvider: ConfigurationProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        response.headers.values(PlatformRequirementsHeader.NAME).forEach { value ->
            platformRequirementsRepository.addPlatformRequirements(PlatformRequirementsHeader.parse(value))
        }
        response.headers.values(FeatureRequirementsHeader.NAME).forEach { value ->
            featureRequirementsRepository.addRequiredFeatures(FeatureRequirementsHeader.parse(value))
        }
        platformRequirementsRepository.addPlatformRequirements(simulatedPlatformRequirements())
        if (configurationProvider.upgradeHintSimulateFeature) {
            featureRequirementsRepository.addRequiredFeatures(SIMULATED_FEATURE)
        }
        return response
    }

    private fun simulatedPlatformRequirements() = PlatformRequirements(
        suggested = SIMULATED_VERSION.takeIf { configurationProvider.upgradeHintSimulateSuggested },
        required = SIMULATED_VERSION.takeIf { configurationProvider.upgradeHintSimulateRequired },
    )

    private companion object {
        /** Above any Drive SDK version. */
        val SIMULATED_VERSION = PlatformVersion(major = 999, minor = 0, patch = 0)

        /** The highest of the 63 drive bits, which no app will support. */
        val SIMULATED_FEATURE = FeatureRequirements(drive = 1L shl 62)
    }
}
