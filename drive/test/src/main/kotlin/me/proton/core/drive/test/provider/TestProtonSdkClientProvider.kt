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

package me.proton.core.drive.test.provider

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.extension.userId
import me.proton.core.drive.link.domain.provider.ProtonSdkClientProvider
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.drive.sdk.ProtonSdkClient
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/** Routes by volume type to the Drive or Photos test provider, as the app's provider does. */
@Singleton
class TestProtonSdkClientProvider @Inject constructor(
    private val driveClientProvider: TestProtonDriveClientProvider,
    private val photosClientProvider: TestProtonPhotosClientProvider
) : ProtonSdkClientProvider {

    /** When set, every overload returns it instead of routing. */
    var client: ProtonSdkClient? = null

    /** The arguments of each call, per overload, recorded even when [client] is set; thread-safe. */
    val linkRequests: MutableList<LinkId> = Collections.synchronizedList(mutableListOf())
    val volumeTypeRequests: MutableList<Pair<UserId, Volume.Type>> = Collections.synchronizedList(mutableListOf())
    val volumeIdRequests: MutableList<Pair<UserId, VolumeId>> = Collections.synchronizedList(mutableListOf())

    // Unlike the app, the link and volume overloads don't look up the volume type: they use the Drive client.
    override suspend fun getOrCreate(linkId: LinkId): Result<ProtonSdkClient> {
        linkRequests += linkId
        return route(linkId.userId, Volume.Type.REGULAR)
    }

    override suspend fun getOrCreate(userId: UserId, volumeType: Volume.Type): Result<ProtonSdkClient> {
        volumeTypeRequests += userId to volumeType
        return route(userId, volumeType)
    }

    override suspend fun getOrCreate(userId: UserId, volumeId: VolumeId): Result<ProtonSdkClient> {
        volumeIdRequests += userId to volumeId
        return route(userId, Volume.Type.REGULAR)
    }

    private suspend fun route(userId: UserId, volumeType: Volume.Type): Result<ProtonSdkClient> {
        client?.let { override -> return Result.success(override) }
        return when (volumeType) {
            Volume.Type.REGULAR -> driveClientProvider.getOrCreate(userId)
            Volume.Type.PHOTO -> photosClientProvider.getOrCreate(userId)
            Volume.Type.UNKNOWN -> Result.failure(IllegalStateException("No SDK client for an unknown volume type"))
        }
    }
}
