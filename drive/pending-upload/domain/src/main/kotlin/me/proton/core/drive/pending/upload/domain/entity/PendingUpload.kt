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

package me.proton.core.drive.pending.upload.domain.entity

import me.proton.core.domain.entity.UserId
import me.proton.core.drive.announce.event.domain.entity.Event
import me.proton.core.drive.base.domain.entity.Bytes
import me.proton.core.drive.base.domain.entity.TimestampMs
import me.proton.core.drive.link.domain.entity.FolderId

data class PendingUpload(
    val userId: UserId,
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Bytes,
    val origin: Origin,
    val destination: FolderId?,
    val createdAt: TimestampMs,
    val isComplete: Boolean,
    val lastOutcome: Outcome?,
    val lastReason: Event.Upload.Reason?,
) {
    enum class Origin {
        SHARE,
        CAMERA,
        SCAN,
        AUDIO_RECORDING,
        OTHER_APP,
        UNKNOWN,
    }

    enum class Outcome {
        FAILED,
        CANCELLED,
    }
}
