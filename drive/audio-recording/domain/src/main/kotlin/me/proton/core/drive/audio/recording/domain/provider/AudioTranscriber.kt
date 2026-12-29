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

import kotlinx.coroutines.flow.Flow
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionException
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionProgress
import java.io.File

/**
 * Turns a recording into text on the device. Everything above the data layer uses only this
 * interface, so the engine behind it can be replaced. Every implementation honours this contract:
 *
 * - **Input:** the app's recording, AAC in MPEG-4 (`.m4a`), mono. An engine that needs another format
 *   converts it itself.
 * - **On the device:** the audio and the text never leave the device. The only network use allowed is
 *   downloading a language that is not on the device, and a language with
 *   [TranscriptionLanguage.isOnDevice] transcribes offline.
 * - **Order of emissions:**
 *   1. [TranscriptionProgress.Downloading], zero or more times, only when the language must be
 *      downloaded first: [TranscriptionLanguage.isOnDevice] was false, or the language was removed from
 *      the device since.
 *   2. [TranscriptionProgress.Transcribing], zero or more times; an engine without partial results
 *      emits none. After a download, or when [TranscriptionLanguage.isOnDevice] was false, it comes at
 *      least once, when transcribing starts (with empty text if nothing is recognised yet): a caller
 *      shows a download until then.
 *   3. [TranscriptionProgress.Finished], exactly once and last. Its text is empty when no speech was
 *      recognised.
 * - **Errors** are thrown only as [TranscriptionException]; a `CancellationException` is rethrown as is.
 *   The cause of [TranscriptionException.Failed] gives only the engine's error class or codes, never
 *   the engine's messages, which are not checked and can name the language. Errors that are not an
 *   `Exception`, such as `OutOfMemoryError`, pass through unchanged, as the app's catch sites take
 *   only `Exception`.
 * - **Cancellation:** cancelling the collector stops the engine and releases its resources.
 * - **Logging:** no text, file paths or names.
 */
interface AudioTranscriber {

    /**
     * The languages this device can transcribe on the device, in a stable order; empty when it cannot
     * transcribe at all. An engine that is missing or fails gives an empty list, not an error; only a
     * `CancellationException` is thrown, and errors that are not an `Exception` pass through.
     */
    suspend fun getLanguages(): List<TranscriptionLanguage>

    /** Transcribes [audio] on the device in [language], one of [getLanguages]. */
    fun transcribe(audio: File, language: TranscriptionLanguage): Flow<TranscriptionProgress>
}
