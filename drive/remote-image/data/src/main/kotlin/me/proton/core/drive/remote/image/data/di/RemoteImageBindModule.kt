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

package me.proton.core.drive.remote.image.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import me.proton.core.drive.remote.image.data.repository.RemoteImageRepositoryImpl
import me.proton.core.drive.remote.image.data.repository.RemoteImageSettingsRepositoryImpl
import me.proton.core.drive.remote.image.domain.repository.RemoteImageRepository
import me.proton.core.drive.remote.image.domain.repository.RemoteImageSettingsRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface RemoteImageBindModule {

    @Binds
    @Singleton
    fun bindsRemoteImageRepositoryImpl(impl: RemoteImageRepositoryImpl): RemoteImageRepository

    @Binds
    @Singleton
    fun bindsRemoteImageSettingsRepositoryImpl(
        impl: RemoteImageSettingsRepositoryImpl,
    ): RemoteImageSettingsRepository
}
