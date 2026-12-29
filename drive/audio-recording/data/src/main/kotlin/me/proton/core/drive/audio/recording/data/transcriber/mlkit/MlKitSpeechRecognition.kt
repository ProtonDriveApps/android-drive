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

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import kotlinx.coroutines.flow.Flow
import java.io.Closeable
import java.io.File

/**
 * The part of ML Kit that [MlKitAudioTranscriber] uses, so its unit tests can replace ML Kit;
 * [DefaultMlKitSpeechRecognition] is the real one.
 */
internal interface MlKitSpeechRecognition {

    /** Whether the device can run ML Kit's Basic mode at all (API 31 and higher). */
    val isSupported: Boolean

    /** Whether the device has a network, to tell a download failure without one from other failures. */
    fun isNetworkAvailable(): Boolean

    /** A recogniser for [languageTag], one of [MLKIT_LANGUAGES]' tags; the caller closes it. */
    fun getClient(languageTag: String): MlKitSpeechRecognizer
}

/** ML Kit's `SpeechRecognizer` for one language, in Basic mode. */
internal interface MlKitSpeechRecognizer : Closeable {

    /** One of ML Kit's `FeatureStatus` values. */
    suspend fun checkStatus(): Int

    fun download(): Flow<DownloadStatus>

    /** Recognises the whole [audio] file, an audio track the platform decodes; collecting starts the recognition. */
    fun startRecognition(audio: File): Flow<SpeechRecognizerResponse>

    suspend fun stopRecognition()
}
