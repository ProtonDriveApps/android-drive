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

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import me.proton.core.drive.upgrade.hint.data.interceptor.RequirementsInterceptor
import me.proton.core.network.domain.interceptor.InterceptorInfo
import me.proton.core.network.domain.interceptor.InterceptorInfo.Priority
import okhttp3.Interceptor
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object UpgradeHintNetworkModule {

    @Provides
    @Singleton
    @IntoSet
    fun provideRequirementsInterceptor(interceptor: RequirementsInterceptor): Pair<InterceptorInfo, Interceptor> =
        // Core warns when two interceptors share a priority: MEDIUM and MEDIUM + 1 are taken.
        InterceptorInfo(priority = Priority(Priority.MEDIUM.value + 2)) to interceptor
}
