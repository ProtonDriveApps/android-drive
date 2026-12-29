/*
 * Copyright (c) 2025 Proton AG.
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

package me.proton.core.drive.photo.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.extension.getOrNull
import me.proton.core.drive.base.domain.log.LogTag.PHOTO
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.photo.domain.entity.TagsMigrationFile
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.util.kotlin.CoreLogger
import javax.inject.Inject

class TagsMigrationPrepareFileForVolume @Inject constructor(
    private val getTagsMigrationFiles: GetTagsMigrationFiles,
    private val prepareFile: TagsMigrationPrepareFile,
    private val configurationProvider: ConfigurationProvider,
) {
    /** Prepares every idle file; a pass where every file fails throws the first error, with the others suppressed. */
    suspend operator fun invoke(userId: UserId, volumeId: VolumeId) = coRunCatchingException {
        var files: List<TagsMigrationFile>
        do {
            files = getTagsMigrationFiles(
                userId = userId,
                volumeId = volumeId,
                state = TagsMigrationFile.State.IDLE,
                count = configurationProvider.dbPageSize,
            ).getOrThrow()

            if (files.isNotEmpty()) {
                CoreLogger.i(PHOTO, "Preparing ${files.size} files")
                val results = files.map { file -> prepareFile(volumeId, file.fileId) }
                results.zip(files).mapNotNull { (result, file) ->
                    result.getOrNull(PHOTO, "Failed to prepare file for photo ${file.fileId.id.logId()}")
                }.count().let { count ->
                    CoreLogger.i(PHOTO, "Prepare found $count files locally")
                }
                // Failed files go back to IDLE, so a pass where all fail would pick them again forever.
                val errors = results.mapNotNull { result -> result.exceptionOrNull() }
                if (errors.size == results.size) {
                    throw errors.first().withSuppressed(errors.drop(1))
                }
            }
        } while (files.isNotEmpty())
    }
}

/** Keeps every file's error, so the caller can still tell whether any of them is worth retrying. */
private fun Throwable.withSuppressed(others: List<Throwable>): Throwable = apply {
    others.filter { other -> other !== this }.distinct().forEach(::addSuppressed)
}
