/*
 * Copyright (c) 2023-2024 Proton AG.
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

package me.proton.core.drive.feature.flag.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.extension.requireIsInstance
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.feature.flag.data.db.DriveFeatureFlagDatabase
import me.proton.core.drive.feature.flag.data.db.entity.DriveFeatureFlagRefreshEntity
import me.proton.core.drive.feature.flag.data.extension.toFeatureFlag
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlag
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId
import me.proton.core.drive.feature.flag.domain.repository.FeatureFlagRepository
import me.proton.core.featureflag.domain.entity.FeatureId
import me.proton.core.featureflag.domain.repository.FeatureFlagLocalDataSource
import javax.inject.Inject
import me.proton.core.featureflag.domain.repository.FeatureFlagRepository as CoreFeatureFlagRepository

class FeatureFlagRepositoryImpl @Inject constructor(
    private val coreFeatureFlagRepository: CoreFeatureFlagRepository,
    private val featureFlagLocalDataSource: FeatureFlagLocalDataSource,
    private val db: DriveFeatureFlagDatabase
) : FeatureFlagRepository {

    override suspend fun getFeatureFlag(featureFlagId: FeatureFlagId): FeatureFlag? =
        coreFeatureFlagRepository.get(
            featureFlagId.userId,
            FeatureId(featureFlagId.id),
        )?.toFeatureFlag(featureFlagId.userId)

    override suspend fun getFeatureFlagFlow(featureFlagId: FeatureFlagId): Flow<FeatureFlag?> =
        coreFeatureFlagRepository.observe(
            featureFlagId.userId,
            FeatureId(featureFlagId.id),
        ).map {
            it?.toFeatureFlag(featureFlagId.userId)
        }

    override fun getLocalFeatureFlagFlow(featureFlagId: FeatureFlagId): Flow<FeatureFlag?> {
        val featureId = FeatureId(featureFlagId.id)
        return featureFlagLocalDataSource.observe(featureFlagId.userId, setOf(featureId)).map { featureFlags ->
            featureFlags.associateBy { featureFlag -> featureFlag.featureId }[featureId]
                ?.toFeatureFlag(featureFlagId.userId)
        }
    }

    override suspend fun refresh(
        featureFlagId: FeatureFlagId,
        refreshId: FeatureFlagRepository.RefreshId,
    ) = when (featureFlagId) {
        is FeatureFlagId.Unleash -> refresh(featureFlagId.userId, refreshId)
        is FeatureFlagId.Legacy -> refreshLegacy(featureFlagId, refreshId)
    }

    override suspend fun refresh(
        userId: UserId,
        refreshId: FeatureFlagRepository.RefreshId,
    ) = coRunCatchingException {
        coreFeatureFlagRepository.getAll(userId)
        db.driveFeatureFlagRefreshDao.insertOrUpdate(
            DriveFeatureFlagRefreshEntity(
                userId = userId,
                id = refreshId.id,
                lastFetchTimestamp = System.currentTimeMillis(),
            )
        )
    }

    override suspend fun getLastRefreshTimestamp(
        userId: UserId,
        refreshId: FeatureFlagRepository.RefreshId,
    ): TimestampMs? =
        db.driveFeatureFlagRefreshDao.get(userId, refreshId.id)?.let { value ->
            TimestampMs(value)
        }

    private suspend fun refreshLegacy(
        featureFlagId: FeatureFlagId.Legacy,
        refreshId: FeatureFlagRepository.RefreshId,
    ): Result<Unit> = coRunCatchingException {
        requireIsInstance<FeatureFlagRepository.RefreshId.Legacy>(refreshId) {
            "$featureFlagId of type FeatureFlagId.Legacy requires $refreshId of type FeatureFlagRepository.RefreshId.Legacy"
        }
        val userId = featureFlagId.userId
        coreFeatureFlagRepository.get(
            userId = userId,
            featureId = FeatureId(featureFlagId.id),
            refresh = true,
        )?.also {
            db.driveFeatureFlagRefreshDao.insertOrUpdate(
                DriveFeatureFlagRefreshEntity(
                    userId = userId,
                    id = refreshId.id,
                    lastFetchTimestamp = System.currentTimeMillis(),
                )
            )
        }
    }

    override suspend fun update(featureFlagId: FeatureFlagId.Legacy, value: Boolean): Result<Unit> =
        coRunCatchingException {
            coreFeatureFlagRepository.get(
                userId = featureFlagId.userId,
                featureId = FeatureId(id = featureFlagId.id),
            )?.let { featureFlag ->
                coreFeatureFlagRepository.update(featureFlag.copy(value = value))
            }
        }
}
