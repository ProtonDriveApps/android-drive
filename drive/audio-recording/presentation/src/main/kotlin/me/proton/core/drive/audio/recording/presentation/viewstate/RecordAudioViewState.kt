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

package me.proton.core.drive.audio.recording.presentation.viewstate

import androidx.compose.runtime.Immutable

@Immutable
data class RecordAudioViewState(
    val elapsed: String,
    val level: Float,
    val isRecording: Boolean,
    val showDiscardConfirmation: Boolean,
    /** The latest sound levels, oldest first, for the waveform. */
    val levels: List<Float> = emptyList(),
    /** How many levels were sampled so far; it moves the waveform on also when a level repeats. */
    val levelCount: Long = 0L
)
