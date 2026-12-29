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

package me.proton.core.drive.test

import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.extension.MiB
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

@Singleton
class TestConfigurationProvider @Inject constructor() : ConfigurationProvider {
    override val host: String
        get() = throw IllegalStateException("not configured")
    override val baseUrl: String
        get() = testBaseUrl
    override val appVersionHeader: String = "android-drive-test@1.0.0"

    override var apiPageSize: Int = 150
    override var trashBatchSize: Int = super.trashBatchSize
    override var backupLeftSpace: Bytes = 25.MiB
    override var minFreeSpaceToKeepUploadedFile: Bytes = super.minFreeSpaceToKeepUploadedFile
    override var allowBackupDeletedFilesEnabled: Boolean = super.allowBackupDeletedFilesEnabled
    override var maxMarkdownRemoteImageSize: Bytes = super.maxMarkdownRemoteImageSize
    override var maxMarkdownImageDimension: Int = super.maxMarkdownImageDimension
    override var maxConcurrentMarkdownImageLoads: Int = super.maxConcurrentMarkdownImageLoads
    override var maxMarkdownImageMemory: Bytes = super.maxMarkdownImageMemory
    override var maxMarkdownImageSourcePixels: Long = super.maxMarkdownImageSourcePixels
    override var uploadLimitThreshold: Int = Int.MAX_VALUE
    override var pendingUploadIncomingMaxAge: Duration = super.pendingUploadIncomingMaxAge
    override var disableFeatureFlagInDevelopment: Boolean = false

    override var useExceptionMessage: Boolean = super.useExceptionMessage
    override var thumbnailBatchDelay: Duration = super.thumbnailBatchDelay
    override var thumbnailBatchTimeout: Duration = super.thumbnailBatchTimeout

    override var sdkQueueTimeout: Duration = super.sdkQueueTimeout
    override var tagsMigrationDownloadRetryDelay: Duration = super.tagsMigrationDownloadRetryDelay
    override var tagsMigrationDownloadMaxRetryDelay: Duration = super.tagsMigrationDownloadMaxRetryDelay

    // Tests observe the item lifecycle through TestItemLifecycle.
    override var itemLifecycleLogEnabled: Boolean = true

    companion object {
        lateinit var testBaseUrl: String
    }
}
