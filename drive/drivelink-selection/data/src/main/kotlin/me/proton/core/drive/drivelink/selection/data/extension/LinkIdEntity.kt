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

package me.proton.core.drive.drivelink.selection.data.extension

import me.proton.core.drive.drivelink.selection.data.db.entity.LinkIdEntity
import me.proton.core.drive.drivelink.selection.data.db.entity.SelectedLinkIdEntity
import me.proton.core.drive.drivelink.selection.data.db.entity.SelectedTrashedLinkIdEntity
import me.proton.core.drive.drivelink.selection.domain.entity.SelectedLinkId
import me.proton.core.drive.drivelink.selection.domain.entity.SelectedTrashedLinkId
import me.proton.core.drive.link.data.api.entity.LinkDto
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.volume.domain.entity.VolumeId

fun LinkIdEntity.toLinkId(): LinkId? {
    val shareId = ShareId(userId, shareId)
    return when (type) {
        LinkDto.TYPE_FOLDER -> FolderId(shareId, id)
        LinkDto.TYPE_FILE -> FileId(shareId, id)
        LinkDto.TYPE_ALBUM -> AlbumId(shareId, id)
        else -> null
    }
}

fun SelectedLinkIdEntity.toSelectedLinkId(): SelectedLinkId? = link.toLinkId()?.let { linkId ->
    SelectedLinkId(
        linkId = linkId,
        parentId = parentId?.let { parentId ->
            when (parentType) {
                LinkDto.TYPE_ALBUM -> AlbumId(linkId.shareId, parentId)
                else -> FolderId(linkId.shareId, parentId)
            }
        },
    )
}

fun SelectedTrashedLinkIdEntity.toSelectedTrashedLinkId(): SelectedTrashedLinkId? = link.toLinkId()?.let { linkId ->
    SelectedTrashedLinkId(
        linkId = linkId,
        volumeId = VolumeId(volumeId),
    )
}
