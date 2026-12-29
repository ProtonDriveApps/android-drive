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

import me.proton.core.drive.base.domain.entity.Percentage

/**
 * What a transcription emits. The order is part of the contract of
 * [me.proton.core.drive.audio.recording.domain.provider.AudioTranscriber].
 */
sealed interface TranscriptionProgress {

    /** The language is being downloaded; [progress] is null when the size is not known. */
    data class Downloading(val progress: Percentage?) : TranscriptionProgress

    /** The text recognised so far. */
    data class Transcribing(val text: String) : TranscriptionProgress

    /** The whole transcript; empty when no speech was recognised. */
    data class Finished(val text: String) : TranscriptionProgress
}
