/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */
package me.proton.android.drive.photos.data.usecase

import kotlinx.coroutines.delay
import me.proton.core.drive.base.data.entity.LoggerLevel
import me.proton.core.drive.base.data.extension.isRetryable
import me.proton.core.drive.base.data.extension.log
import me.proton.core.drive.base.domain.log.LogTag.PHOTO
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.drivelink.download.domain.entity.NetworkType
import me.proton.core.drive.drivelink.download.domain.usecase.DownloadActiveRevision
import me.proton.core.drive.link.domain.entity.FileId
import javax.inject.Inject

/**
 * Queues the tags migration download of a prepared file, retrying a retryable failure (offline, 5xx)
 * with a doubling delay until it succeeds or the caller cancels; fails on a non-retryable error.
 */
class StartTagsMigrationDownload @Inject constructor(
    private val downloadActiveRevision: DownloadActiveRevision,
    private val configurationProvider: ConfigurationProvider,
) {
    suspend operator fun invoke(fileId: FileId): Result<Unit> = coRunCatchingException {
        var retryDelay = configurationProvider.tagsMigrationDownloadRetryDelay
        while (true) {
            val error = downloadActiveRevision(
                fileId = fileId,
                retryable = true,
                networkType = NetworkType.UNMETERED,
            ).exceptionOrNull() ?: return@coRunCatchingException
            if (!error.isRetryable) throw error
            // Below ERROR: a backend outage would otherwise report an error every retry on every device.
            error.log(
                tag = PHOTO,
                message = "Retrying the download start of ${fileId.id.logId()} in $retryDelay",
                level = LoggerLevel.WARNING,
            )
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(configurationProvider.tagsMigrationDownloadMaxRetryDelay)
        }
    }
}
