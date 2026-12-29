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

package me.proton.core.drive.pending.upload.data.extension

import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.base.domain.extension.bytes
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.pending.upload.data.db.entity.PendingUploadEntity
import me.proton.core.drive.pending.upload.domain.entity.PendingUpload
import me.proton.core.drive.share.domain.entity.ShareId

fun PendingUploadEntity.toPendingUpload() = PendingUpload(
    userId = userId,
    id = id,
    name = name,
    mimeType = mimeType,
    size = size.bytes,
    origin = origin,
    destination = if (destinationShareId != null && destinationFolderId != null) {
        FolderId(ShareId(userId, destinationShareId), destinationFolderId)
    } else {
        null
    },
    createdAt = TimestampMs(createdAt),
    isComplete = isComplete,
    lastOutcome = lastOutcome,
    lastReason = lastReason,
)

fun PendingUpload.toPendingUploadEntity() = PendingUploadEntity(
    userId = userId,
    id = id,
    name = name,
    mimeType = mimeType,
    size = size.value,
    origin = origin,
    destinationShareId = destination?.shareId?.id,
    destinationFolderId = destination?.id,
    createdAt = createdAt.value,
    isComplete = isComplete,
    lastOutcome = lastOutcome,
    lastReason = lastReason,
)
