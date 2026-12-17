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

import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.upload.domain.resolver.UriResolver
import javax.inject.Inject

// The pick result's grant dies with the activity, take it before that.
class AcquireUploadUri @Inject constructor(
    private val uriResolver: UriResolver,
) {
    suspend operator fun invoke(uriString: String): Result<Unit> = coRunCatchingException {
        acquire(uriString)
    }

    suspend operator fun invoke(uriStrings: List<String>): Result<Unit> = coRunCatchingException {
        uriStrings
            .map { uriString -> permissionUriString(uriString) }
            .distinct()
            .forEach { permissionUriString -> uriResolver.acquire(permissionUriString) }
    }

    private suspend fun acquire(uriString: String) =
        uriResolver.acquire(permissionUriString(uriString))

    // Take the grant on the same uri the release will target, the two must not diverge.
    private suspend fun permissionUriString(uriString: String): String =
        uriResolver.permissionUriString(uriString) ?: uriString
}
