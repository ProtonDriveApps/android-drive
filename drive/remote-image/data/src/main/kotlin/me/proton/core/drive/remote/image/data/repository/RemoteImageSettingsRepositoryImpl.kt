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

package me.proton.core.drive.remote.image.data.repository

import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.data.datastore.GetUserDataStore
import me.proton.core.drive.remote.image.domain.repository.RemoteImageSettingsRepository
import java.io.IOException
import javax.inject.Inject

class RemoteImageSettingsRepositoryImpl @Inject constructor(
    private val getUserDataStore: GetUserDataStore,
) : RemoteImageSettingsRepository {

    /**
     * Off when the user never changed it, so nothing is requested before the user decides. When the
     * user's preferences cannot be read (an `IOException`, including a corrupted file), the flow
     * emits `false` and completes: the setting protects privacy, so an unknown choice must not load
     * images.
     */
    override fun loadRemoteImagesAutomatically(userId: UserId): Flow<Boolean> = flow {
        emitAll(
            getUserDataStore(userId).data
                .map { preferences -> preferences[GetUserDataStore.Keys.markdownPreviewLoadRemoteImages] ?: false }
                .catch { cause ->
                    if (cause is IOException) {
                        emit(false)
                    } else {
                        throw cause
                    }
                }
        )
    }.distinctUntilChanged()

    override suspend fun setLoadRemoteImagesAutomatically(userId: UserId, value: Boolean) {
        getUserDataStore(userId).edit { preferences ->
            preferences[GetUserDataStore.Keys.markdownPreviewLoadRemoteImages] = value
        }
    }
}
