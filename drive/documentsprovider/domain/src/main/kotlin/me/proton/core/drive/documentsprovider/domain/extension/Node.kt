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

package me.proton.core.drive.documentsprovider.domain.extension

import me.proton.core.drive.base.domain.extension.toHex
import me.proton.drive.sdk.entity.AlbumNode
import me.proton.drive.sdk.entity.FileNode
import me.proton.drive.sdk.entity.FolderNode
import me.proton.drive.sdk.entity.Node
import me.proton.drive.sdk.entity.PhotoNode
import me.proton.drive.sdk.entity.RevisionUid

/** The hex SHA1 the uploader claimed for the active revision, the same value as the xAttr digest; null when absent. */
internal val Node.claimedSha1: String?
    get() = when (this) {
        is FileNode -> activeRevision.claimedDigests?.sha1?.toHex()
        is PhotoNode -> activeRevision.claimedDigests?.sha1?.toHex()
        is FolderNode, is AlbumNode -> null
    }

/** The active revision of a file or photo; null for a folder or an album. */
internal val Node.activeRevisionUid: RevisionUid?
    get() = when (this) {
        is FileNode -> activeRevision.uid
        is PhotoNode -> activeRevision.uid
        is FolderNode, is AlbumNode -> null
    }
