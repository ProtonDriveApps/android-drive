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

/**
 * Why a transcription failed. None of them carries a message, and the cause of [Failed] must not
 * carry the engine's messages either, only its error class and codes, so logging one cannot leak the
 * audio, the text or the language. They keep no suppressed exceptions, which `use {}` and coroutine
 * scopes would otherwise attach with the engine's messages.
 */
sealed class TranscriptionException(cause: Throwable? = null) : Exception(null, cause, false, true) {

    /** The language must be downloaded first and there is no network. */
    class NoConnection : TranscriptionException()

    /** The language can no longer be transcribed on this device. */
    class Unavailable : TranscriptionException()

    /** Any other failure of the engine; [cause] describes it without the engine's messages. */
    class Failed(cause: Throwable? = null) : TranscriptionException(cause)
}
