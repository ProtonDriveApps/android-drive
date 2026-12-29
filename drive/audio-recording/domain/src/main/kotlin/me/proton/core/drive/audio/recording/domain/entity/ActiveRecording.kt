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

package me.proton.core.drive.audio.recording.domain.entity

import kotlinx.coroutines.flow.Flow
import java.io.File

/** A recording in progress, written to [file]. */
interface ActiveRecording {
    val file: File

    /** Sound level between 0 and 1, sampled while recording; completes when the recording ends. */
    val level: Flow<Float>

    /** Emits once when the recording ends on its own, without [stop]. */
    val stopped: Flow<StopReason>

    /**
     * Ends the recording. On success [file] is kept and playable; on failure (for example nothing was
     * recorded yet) [file] is deleted. Calling it again returns the same outcome; after the recording
     * ended on its own it returns success for [StopReason.STORAGE_FULL] and failure for
     * [StopReason.ERROR].
     */
    suspend fun stop(): Result<Unit>
}
