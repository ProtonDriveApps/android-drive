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

package me.proton.core.drive.drivelink.download.domain.extension

import me.proton.core.drive.drivelink.domain.entity.DriveLink
import me.proton.core.drive.drivelink.domain.extension.nodeUid
import me.proton.core.drive.drivelink.domain.extension.revisionUid
import me.proton.core.drive.link.domain.entity.AlbumContext
import me.proton.core.drive.link.domain.entity.FolderContext
import me.proton.core.drive.link.domain.entity.NodeContext
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.link.domain.extension.userId

val DriveLink.File.revisionContext: RevisionContext
    get() = RevisionContext(id.userId, revisionUid, volumeType)

/** Unlike [DriveLink.nodeContext], a file resolves to a [RevisionContext]. */
val DriveLink.downloadContext: NodeContext get() = when (this) {
    is DriveLink.File -> revisionContext
    is DriveLink.Folder -> FolderContext(id.userId, nodeUid, volumeType)
    is DriveLink.Album -> AlbumContext(id.userId, nodeUid, volumeType)
}
