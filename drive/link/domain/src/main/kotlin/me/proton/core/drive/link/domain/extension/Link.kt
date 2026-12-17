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

package me.proton.core.drive.link.domain.extension

import me.proton.core.drive.link.domain.entity.AlbumContext
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.volume.domain.entity.Volume
import me.proton.core.drive.volume.domain.entity.VolumeId

val Link.File.isPhoto : Boolean get() = photoCaptureTime != null

val Link.hasShareLink: Boolean
    get() = sharingDetails?.shareUrlId != null

val Link.isSharedByLinkOrWithUsers: Boolean
    get() = sharingDetails?.shareId != null

val Link.nameKey: String
    get() = parentId?.id?.let { parentId -> "name.$parentId.$hash"} ?: "name.${id.id}.$hash"

fun Link.nodeUid(volumeId: VolumeId) = id.nodeUid(volumeId)

fun Link.File.revisionUid(volumeId: VolumeId) = id.revisionUid(volumeId, activeRevisionId)

/** A file resolves to a [RevisionContext] as it always knows its active revision. */
fun Link.nodeContext(volumeId: VolumeId, volumeType: Volume.Type): NodeContext = when (this) {
    is Link.File -> RevisionContext(id.userId, revisionUid(volumeId), volumeType)
    is Link.Folder -> FolderContext(id.userId, nodeUid(volumeId), volumeType)
    is Link.Album -> AlbumContext(id.userId, nodeUid(volumeId), volumeType)
}
