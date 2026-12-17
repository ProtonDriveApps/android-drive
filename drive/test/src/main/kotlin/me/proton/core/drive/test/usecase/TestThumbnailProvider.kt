/*
 * Copyright (c) 2024 Proton AG.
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

package me.proton.core.drive.test.usecase

import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.thumbnail.domain.usecase.CreateThumbnail
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TestThumbnailProvider @Inject constructor() : CreateThumbnail.Provider {

    /** Returned for every request; none by default. */
    var thumbnail: ByteArray? = null

    /** When set, every request fails with it. */
    var failure: Throwable? = null

    val requests: MutableList<Request> = Collections.synchronizedList(mutableListOf())

    override suspend fun getThumbnail(
        uriString: String,
        mimeType: String,
        maxWidth: Int,
        maxHeight: Int,
        maxSize: Bytes
    ): ByteArray? {
        requests += Request(uriString, mimeType, maxWidth, maxHeight)
        failure?.let { error -> throw error }
        return thumbnail
    }

    data class Request(
        val uriString: String,
        val mimeType: String,
        val maxWidth: Int,
        val maxHeight: Int
    )
}
