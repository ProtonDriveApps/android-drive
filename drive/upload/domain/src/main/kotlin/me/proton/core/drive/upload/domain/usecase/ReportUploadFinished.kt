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

package me.proton.core.drive.upload.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.upload.domain.entity.UploadSourceResult
import me.proton.core.drive.upload.domain.handler.UploadSourceHandler
import javax.inject.Inject

class ReportUploadFinished @Inject constructor(
    private val uploadSourceHandlers: @JvmSuppressWildcards Set<UploadSourceHandler>,
) {
    suspend operator fun invoke(
        userId: UserId,
        uriString: String,
        result: UploadSourceResult,
    ): Result<Unit> {
        val errors = uploadSourceHandlers.mapNotNull { handler -> handler.report(userId, uriString, result) }
        val error = errors.firstOrNull() ?: return Result.success(Unit)
        errors.drop(1)
            .filter { other -> other !== error }
            .forEach { other -> error.addSuppressed(other) }
        return Result.failure(error)
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun UploadSourceHandler.report(
        userId: UserId,
        uriString: String,
        result: UploadSourceResult,
    ): Exception? = try {
        onUploadFinished(userId, uriString, result)
        null
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        e
    } catch (e: Exception) {
        e
    }
}
