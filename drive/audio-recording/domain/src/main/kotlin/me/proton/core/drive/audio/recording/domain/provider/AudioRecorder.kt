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

package me.proton.core.drive.audio.recording.domain.provider

import me.proton.core.drive.audio.recording.domain.entity.ActiveRecording
import java.io.File

interface AudioRecorder {

    /** Whether the device has a microphone. */
    val isAvailable: Boolean

    /**
     * Starts recording into [file] as AAC in MPEG-4. On failure nothing is recording and [file] does
     * not exist.
     */
    suspend fun start(file: File): Result<ActiveRecording>
}
