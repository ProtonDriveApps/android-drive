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

package me.proton.core.drive.documentsprovider.domain.usecase

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import me.proton.core.accountmanager.domain.AccountManager
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.documentsprovider.domain.repository.DocumentsProviderRepository
import me.proton.core.drive.feature.flag.domain.entity.FeatureFlagId.Companion.driveAndroidDocumentsProviderUploadDisabled
import me.proton.core.drive.feature.flag.domain.extension.off
import me.proton.core.drive.feature.flag.domain.usecase.GetLocalFeatureFlagFlow
import javax.inject.Inject

class NotifyRootsOnUploadChanges @Inject constructor(
    private val accountManager: AccountManager,
    private val getLocalFeatureFlagFlow: GetLocalFeatureFlagFlow,
    private val repository: DocumentsProviderRepository,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<Map<UserId, Boolean>> = accountManager.getAccounts()
        .map { accounts -> accounts.map { account -> account.userId }.distinct() }
        .distinctUntilChanged()
        .flatMapLatest { userIds -> isUploadEnabled(userIds) }
        .distinctUntilChanged()
        .onEach { repository.notifyRootsChanged() }

    private fun isUploadEnabled(userIds: List<UserId>): Flow<Map<UserId, Boolean>> = if (userIds.isEmpty()) {
        flowOf(emptyMap())
    } else {
        combine(
            userIds.map { userId ->
                getLocalFeatureFlagFlow(driveAndroidDocumentsProviderUploadDisabled(userId))
                    .map { featureFlag -> userId to featureFlag.off }
            }
        ) { states -> states.toMap() }
    }
}
