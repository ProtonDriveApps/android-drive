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

package me.proton.core.drive.pending.upload.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import me.proton.core.drive.pending.upload.data.filesystem.PendingFileSystemImpl
import me.proton.core.drive.pending.upload.data.handler.LegacyCopySourceHandler
import me.proton.core.drive.pending.upload.data.handler.PendingUploadNotUploadedSourceHandler
import me.proton.core.drive.pending.upload.data.handler.PendingUploadSourceHandler
import me.proton.core.drive.pending.upload.data.manager.PendingUploadExportManagerImpl
import me.proton.core.drive.pending.upload.data.repository.PendingUploadRepositoryImpl
import me.proton.core.drive.pending.upload.domain.filesystem.PendingFileSystem
import me.proton.core.drive.pending.upload.domain.manager.PendingUploadExportManager
import me.proton.core.drive.pending.upload.domain.repository.PendingUploadRepository
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface PendingUploadBindModule {

    @Binds
    @Singleton
    fun bindsPendingUploadRepositoryImpl(impl: PendingUploadRepositoryImpl): PendingUploadRepository

    @Binds
    @Singleton
    fun bindsPendingUploadExportManagerImpl(impl: PendingUploadExportManagerImpl): PendingUploadExportManager

    @Binds
    @Singleton
    fun bindsPendingFileSystemImpl(impl: PendingFileSystemImpl): PendingFileSystem

    @Binds
    @IntoSet
    fun bindsPendingUploadSourceHandler(impl: PendingUploadSourceHandler): UploadSourceHandler

    @Binds
    @IntoSet
    fun bindsLegacyCopySourceHandler(impl: LegacyCopySourceHandler): UploadSourceHandler

    @Binds
    @IntoSet
    fun bindsPendingUploadNotUploadedSourceHandler(impl: PendingUploadNotUploadedSourceHandler): UploadSourceHandler
}
