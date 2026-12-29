/*
 * Copyright (c) 2022-2024 Proton AG.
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
package me.proton.core.drive.test.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.IntoSet
import dagger.multibindings.StringKey
import me.proton.core.drive.test.handler.TestUploadSourceHandler
import me.proton.core.drive.test.resolver.TestUriResolver
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import me.proton.core.drive.upload.domain.resolver.UriResolver

@Module
@InstallIn(SingletonComponent::class)
object TestUploadModule {
    @Provides @IntoMap
    @StringKey("test")
    fun provideFileUriResolver(uriResolver: TestUriResolver): UriResolver = uriResolver

    @Provides @IntoSet
    fun provideUploadSourceHandler(handler: TestUploadSourceHandler): UploadSourceHandler = handler
}
