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

package me.proton.core.drive.drivelink.download.data.extension

import me.proton.core.drive.drivelink.download.data.db.entity.FileDownloadEntity
import me.proton.core.drive.drivelink.download.domain.entity.DownloadFileLink
import me.proton.core.drive.link.domain.entity.RevisionContext
import me.proton.core.drive.volume.data.extension.toVolumeType
import me.proton.drive.sdk.entity.LegacyRevisionUid

fun FileDownloadEntity.toDownloadFileLink() = DownloadFileLink(
    id = id,
    revisionContext = RevisionContext(
        userId = userId,
        revisionUid = LegacyRevisionUid(
            volumeId = volumeId,
            linkId = fileId,
            revisionId = revisionId,
        ),
        volumeType = volumeType.toVolumeType(),
    ),
    priority = priority,
    retryable = retryable,
    state = state,
    numberOfRetries = numberOfRetries,
    lastRunTimestamp = lastRunTimestamp,
    networkType = networkType,
)
