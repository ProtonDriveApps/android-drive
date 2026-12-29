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

package me.proton.core.drive.audio.recording.data.transcriber.mlkit

import com.google.mlkit.genai.common.GenAiException

/**
 * The cause given to `TranscriptionException.Failed` for an ML Kit, decoder or pipe failure: it keeps
 * the error class or ML Kit's error codes and the stack trace, but not the failure's message or its
 * causes, as their text is not checked for content and can contain the language.
 */
internal class MlKitFailure(failure: Throwable) : Exception(describe(failure)) {

    init {
        stackTrace = failure.stackTrace
    }

    companion object {

        /** ML Kit's error codes, or the error class for other failures, without any message. */
        fun describe(failure: Throwable): String = when (failure) {
            is GenAiException ->
                "error ${failure.errorCode}, AICore ${failure.aiCoreErrorType}/${failure.aiCoreErrorCode}"
            else -> failure.javaClass.simpleName
        }
    }
}
