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

package me.proton.core.drive.upgrade.hint.data.di

import com.google.android.gms.common.GoogleApiAvailability
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import me.proton.core.drive.upgrade.hint.data.provider.GmsPlayServicesProvider
import me.proton.core.drive.upgrade.hint.domain.provider.PlayServicesProvider

@Module
@InstallIn(SingletonComponent::class)
interface PlayServicesModule {

    @Binds
    fun bindPlayServicesProvider(impl: GmsPlayServicesProvider): PlayServicesProvider

    companion object {

        @Provides
        fun provideGoogleApiAvailability(): GoogleApiAvailability = GoogleApiAvailability.getInstance()
    }
}
