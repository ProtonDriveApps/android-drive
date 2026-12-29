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

package me.proton.core.drive.photo.domain.extension

import kotlinx.coroutines.flow.Flow
import me.proton.core.drive.base.domain.api.ProtonApiCode
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult
import me.proton.core.drive.photo.domain.entity.AddToRemoveFromAlbumResult.AddRemovePhotoResult
import me.proton.core.util.kotlin.CoreLogger
import me.proton.drive.sdk.ProtonDriveSdkException
import me.proton.drive.sdk.ProtonSdkError
import me.proton.drive.sdk.entity.NodeResultPair
import me.proton.drive.sdk.entity.NodeUid

/**
 * Pairs already received describe work the server has done, so a failure after some results returns them plus a
 * Failure per unreported photo; it throws only when no result came.
 */
suspend fun Flow<NodeResultPair>.toNodeResultPairs(photoUids: List<NodeUid>): List<NodeResultPair> {
    val results = mutableListOf<NodeResultPair>()
    coRunCatchingException {
        collect { pair -> results += pair }
    }.onFailure { error ->
        if (results.isEmpty()) throw error
        CoreLogger.w(
            LogTag.PHOTO,
            error,
            "Album membership change failed after ${results.size} of ${photoUids.size} results",
        )
        val sdkError = error as? ProtonDriveSdkException
            ?: ProtonDriveSdkException(message = error.message, cause = error)
        val reported = results.map { pair -> pair.nodeUid }.toSet()
        results += photoUids
            .distinct()
            .filterNot { photoUid -> photoUid in reported }
            .map { photoUid -> NodeResultPair.Failure(photoUid, sdkError) }
    }
    return results
}

fun List<NodeResultPair>.toAddToRemoveFromAlbumResult(
    photoIds: Map<NodeUid, FileId>,
): AddToRemoveFromAlbumResult = AddToRemoveFromAlbumResult(
    results = map { pair ->
        val fileId = photoIds[pair.nodeUid]?.id.orEmpty()
        when (pair) {
            is NodeResultPair.Success -> AddRemovePhotoResult.Success(fileId)
            is NodeResultPair.Failure -> AddRemovePhotoResult.Error(
                fileId = fileId,
                code = pair.error.error.toCode(),
                error = pair.error.message,
            )
        }
    },
)

// The SDK rejects a photo already in the album locally, without an API code.
private fun ProtonSdkError?.toCode(): Long = when (this?.type) {
    PHOTO_ALREADY_IN_TARGET -> ProtonApiCode.ALREADY_EXISTS.toLong()
    else -> this?.primaryCode ?: 0L
}

private const val PHOTO_ALREADY_IN_TARGET = "PhotoAlreadyInTargetException"
