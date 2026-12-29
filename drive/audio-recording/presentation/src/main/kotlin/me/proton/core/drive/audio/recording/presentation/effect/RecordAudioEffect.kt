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

package me.proton.core.drive.audio.recording.presentation.effect

import me.proton.core.drive.link.domain.entity.FolderId
import java.io.File

sealed interface RecordAudioEffect {
    /** The recording is finished and kept in [file]; [basename] is its default name. */
    data class NavigateToSave(val folderId: FolderId, val file: File, val basename: String) : RecordAudioEffect

    /** Leave the recording screen; nothing is kept. */
    data object Close : RecordAudioEffect
}
