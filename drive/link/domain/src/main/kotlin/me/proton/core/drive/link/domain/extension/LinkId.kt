/*
 * Copyright (c) 2022-2023 Proton AG.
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
package me.proton.core.drive.link.domain.extension

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.link.domain.entity.AlbumContext
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileContext
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.drive.sdk.entity.LegacyNodeUid
import me.proton.drive.sdk.entity.LegacyRevisionUid
import me.proton.drive.sdk.entity.NodeUid
import me.proton.drive.sdk.entity.RevisionUid

val LinkId.userId: UserId get() = shareId.userId

fun LinkId?.equalsAsLinkId(other: LinkId?): Boolean =
    if (this == null) {
        other == null
    } else {
        shareId == other?.shareId && id == other.id
    }

fun LinkId.nodeUid(volumeId: VolumeId): NodeUid = LegacyNodeUid(
    volumeId = volumeId.id,
    linkId = id,
)

/** Unlike [Link.nodeContext], a file resolves to a [FileContext]: a link id has no revision. */
fun LinkId.nodeContext(volumeId: VolumeId, volumeType: Volume.Type): NodeContext = when (this) {
    is FileId -> FileContext(userId, nodeUid(volumeId), volumeType)
    is FolderId -> FolderContext(userId, nodeUid(volumeId), volumeType)
    is AlbumId -> AlbumContext(userId, nodeUid(volumeId), volumeType)
}

fun LinkId.revisionUid(volumeId: VolumeId, revisionId: String): RevisionUid = LegacyRevisionUid(
    volumeId = volumeId.id,
    linkId = id,
    revisionId = revisionId,
)

val LinkId.decryptedFileName: String
    get() = id
