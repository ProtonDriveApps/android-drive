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

package me.proton.core.drive.drivelink.download.domain.entity

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.nodeUid
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.drive.volume.domain.extension.volumeId
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.RevisionUid

data class DownloadFileLink(
    val id: Long = 0,
    val revisionContext: RevisionContext,
    val priority: Long,
    val retryable: Boolean,
    val state: State,
    val numberOfRetries: Int,
    val lastRunTimestamp: Long? = null,
    val networkType: NetworkType = NetworkType.ANY,
) {
    enum class State {
        IDLE,
        RUNNING,
        FAILED,
    }

    companion object {
        const val USER_PRIORITY = 1_000L
        const val AVAILABLE_OFFLINE_PRIORITY = 10_000L
    }
}

val DownloadFileLink.userId: UserId get() = revisionContext.userId

val DownloadFileLink.revisionUid: RevisionUid get() = revisionContext.revisionUid

val DownloadFileLink.nodeUid: NodeUid get() = revisionUid.nodeUid

val DownloadFileLink.volumeId: VolumeId get() = nodeUid.volumeId

val DownloadFileLink.volumeType: Volume.Type get() = revisionContext.volumeType
