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
import me.proton.core.drive.base.domain.entity.Percentage

/** The transcript on the Save screen. */
@Immutable
sealed interface TranscriptViewState {

    /** Nothing has been transcribed, or a transcription was stopped. */
    data object Idle : TranscriptViewState

    /** The language is being downloaded; [progress] is null when the size is not known. */
    data class Downloading(val progress: Percentage?) : TranscriptViewState

    /** Transcription is running; [text] is what has been recognised so far, not editable. */
    data class Transcribing(val text: String) : TranscriptViewState

    /** The finished transcript, as the user edited it. */
    data class Editable(val text: String) : TranscriptViewState

    /** Transcription finished without recognising any speech. */
    data object NoSpeech : TranscriptViewState

    /** Transcription failed; [reason] says why, and Retry runs it again. */
    data class Failed(val reason: Reason) : TranscriptViewState {
        enum class Reason {
            /** The language must be downloaded first and there is no network. */
            NO_CONNECTION,

            /** Any other failure. */
            OTHER
        }
    }
}
