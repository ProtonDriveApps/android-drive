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

package me.proton.core.drive.remote.image.domain.usecase

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.remote.image.domain.repository.RemoteImageRepository
import java.io.File
import javax.inject.Inject

/**
 * A remote image from the user's cache, otherwise downloaded through Proton's image proxy and
 * cached. Fails with a [me.proton.core.drive.remote.image.domain.entity.RemoteImageError].
 */
class GetRemoteImage @Inject constructor(
    private val repository: RemoteImageRepository,
) {
    suspend operator fun invoke(userId: UserId, url: String): Result<File> = coRunCatchingException {
        repository.getCachedImage(userId, url) ?: repository.fetchImageFromProxy(userId, url)
    }
}
