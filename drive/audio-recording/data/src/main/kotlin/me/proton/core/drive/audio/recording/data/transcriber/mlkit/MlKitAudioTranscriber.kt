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
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionException
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionProgress
import me.proton.core.drive.audio.recording.domain.provider.AudioTranscriber
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration

/**
 * The [AudioTranscriber] over ML Kit's GenAI speech recognition in Basic mode. Nothing outside this
 * package knows ML Kit. Partial results replace each other and final ones add up, so the text shown
 * is the final segments so far, joined with a space, plus the current partial one.
 */
internal class MlKitAudioTranscriber(
    private val speechRecognition: MlKitSpeechRecognition,
    private val configurationProvider: ConfigurationProvider
) : AudioTranscriber {

    /**
     * ML Kit 1.0.0-alpha2 reports a recording without speech as an error with the code `UNKNOWN`,
     * told apart from other errors only by its message.
     */
    private val GenAiException.isNoSpeech: Boolean get() = message.orEmpty().contains(NO_SPEECH_DETECTED)

    /**
     * Whether ML Kit left the language download to the system, which may still download it. On Android 16
     * a language comes from the system's speech services, which first ask the user in a dialog of their
     * own. ML Kit 1.0.0-alpha2 waits about 5 s for the download and then reports it as scheduled, while
     * the dialog stays open. It reports every download failure with the code `NOT_AVAILABLE` and names
     * the reason only in its message; other reasons, such as the user declining in time, are final.
     */
    private val GenAiException.isLeftToTheSystem: Boolean
        get() = errorCode == GenAiException.ErrorCode.NOT_AVAILABLE && message.orEmpty().contains(DOWNLOAD_SCHEDULED)

    /** Whether ML Kit gives no internet connection as the reason of a download failure, in its message. */
    private val GenAiException.isNoInternet: Boolean get() = message.orEmpty().contains(DOWNLOAD_NO_INTERNET)

    override suspend fun getLanguages(): List<TranscriptionLanguage> {
        if (!speechRecognition.isSupported) return emptyList()
        return MLKIT_LANGUAGES.mapNotNull { language ->
            when (statusOf(language)) {
                FeatureStatus.AVAILABLE -> TranscriptionLanguage(language.locale, isOnDevice = true)
                FeatureStatus.DOWNLOADABLE,
                FeatureStatus.DOWNLOADING -> TranscriptionLanguage(language.locale, isOnDevice = false)
                else -> null
            }
        }
    }

    override fun transcribe(audio: File, language: TranscriptionLanguage): Flow<TranscriptionProgress> = flow {
        val mlKitLanguage = MLKIT_LANGUAGES.firstOrNull { mlKitLanguage -> mlKitLanguage.locale == language.locale }
        if (!speechRecognition.isSupported || mlKitLanguage == null) throw TranscriptionException.Unavailable()
        val recognizer = speechRecognition.getClient(mlKitLanguage.tag)
        try {
            val status = recognizer.checkStatusOrThrow()
            val downloaded = when (status) {
                FeatureStatus.AVAILABLE -> false
                FeatureStatus.DOWNLOADABLE,
                FeatureStatus.DOWNLOADING -> {
                    emitDownload(recognizer, wasDownloading = status == FeatureStatus.DOWNLOADING)
                    true
                }
                else -> throw TranscriptionException.Unavailable()
            }
            // Transcribing starts: a caller may show a download until now, and the first words can come much later.
            if (downloaded || !language.isOnDevice) emit(TranscriptionProgress.Transcribing(""))
            emitTranscription(recognizer, audio)
        } finally {
            recognizer.closeQuietly()
        }
    }.catchFailures { cause -> failure(FAILED, cause) }

    private suspend fun statusOf(language: MlKitLanguage): Int = coRunCatchingException {
        val recognizer = speechRecognition.getClient(language.tag)
        try {
            recognizer.checkStatus()
        } finally {
            recognizer.closeQuietly()
        }
    }.getOrElse { error ->
        log("Could not check a transcription language", error)
        FeatureStatus.UNAVAILABLE
    }

    private suspend fun MlKitSpeechRecognizer.checkStatusOrThrow(): Int =
        coRunCatchingException { checkStatus() }.getOrElse { error ->
            throw failure("Could not check the transcription language", error)
        }

    /** Downloads the language; [wasDownloading] tells that the system was already downloading it. */
    private suspend fun FlowCollector<TranscriptionProgress>.emitDownload(
        recognizer: MlKitSpeechRecognizer,
        wasDownloading: Boolean
    ) {
        var bytesToDownload = 0L
        var completed = false
        var leftToTheSystem: GenAiException? = null
        recognizer.download()
            .catch { cause ->
                if (cause is GenAiException && cause.isLeftToTheSystem) {
                    emit(DownloadStatus.DownloadFailed(cause))
                } else {
                    throw cause
                }
            }
            .catchFailures(::downloadFailure)
            .transformWhile { status ->
                emit(status)
                status !is DownloadStatus.DownloadCompleted && status !is DownloadStatus.DownloadFailed
            }
            .collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        bytesToDownload = status.bytesToDownload
                        emit(TranscriptionProgress.Downloading(progressOf(0L, bytesToDownload)))
                    }
                    is DownloadStatus.DownloadProgress -> emit(
                        TranscriptionProgress.Downloading(progressOf(status.totalBytesDownloaded, bytesToDownload))
                    )
                    is DownloadStatus.DownloadFailed -> {
                        if (!status.e.isLeftToTheSystem) throw downloadFailure(status.e)
                        leftToTheSystem = status.e
                    }
                    is DownloadStatus.DownloadCompleted -> completed = true
                }
            }
        val systemDownloadCause = leftToTheSystem
        if (systemDownloadCause != null) {
            awaitSystemDownload(recognizer, systemDownloadCause, wasDownloading)
        } else if (!completed) {
            throw failure("The language download ended without completing", null)
        }
    }

    /**
     * Waits for the language after ML Kit left its download to the system ([isLeftToTheSystem]), showing a
     * download of unknown progress meanwhile, until the language is on the device. Without a network
     * before the download started, it gives `NoConnection` at once. When the download does not go ahead
     * for [ConfigurationProvider.audioTranscriptionDownloadStallTimeout] (it has not started, as when the
     * user declined the system's dialog or did not answer it, or the network is gone while it runs), it
     * fails: with `NoConnection` when there is no network. A short network gap during the download, as
     * when the device changes networks, does not stop the wait. [wasDownloading] tells that the download
     * had started before the transcription did.
     */
    private suspend fun FlowCollector<TranscriptionProgress>.awaitSystemDownload(
        recognizer: MlKitSpeechRecognizer,
        cause: GenAiException,
        wasDownloading: Boolean
    ) {
        val checkInterval = configurationProvider.audioTranscriptionDownloadCheckInterval
        emit(TranscriptionProgress.Downloading(null))
        var stalledFor = Duration.ZERO
        // The system reports DOWNLOADABLE now and then while it downloads, so a download counts as started once seen.
        var hasStarted = wasDownloading
        while (true) {
            val status = recognizer.checkStatusOrThrow()
            when (status) {
                FeatureStatus.AVAILABLE -> return
                FeatureStatus.DOWNLOADING -> hasStarted = true
                FeatureStatus.DOWNLOADABLE -> Unit
                else -> throw TranscriptionException.Unavailable()
            }
            val isOnline = speechRecognition.isNetworkAvailable()
            if (!isOnline && !hasStarted) throw noConnection(cause)
            val isGoingAhead = isOnline && status == FeatureStatus.DOWNLOADING
            stalledFor = if (isGoingAhead) Duration.ZERO else stalledFor + checkInterval
            if (stalledFor > configurationProvider.audioTranscriptionDownloadStallTimeout) {
                throw if (isOnline) failure("The language download did not go ahead", cause) else noConnection(cause)
            }
            delay(checkInterval)
        }
    }

    private suspend fun FlowCollector<TranscriptionProgress>.emitTranscription(
        recognizer: MlKitSpeechRecognizer,
        audio: File
    ) {
        val transcript = Transcript()
        try {
            recognizer.startRecognition(audio)
                .catchFailures { cause -> failure(FAILED, cause) }
                .transformWhile { response ->
                    transcript.add(response)?.let { progress -> emit(progress) }
                    !transcript.isFinished
                }
                .collect { progress -> emit(progress) }
        } catch (e: CancellationException) {
            if (!transcript.isFinished) withContext(NonCancellable) { recognizer.stopQuietly() }
            throw e
        }
        if (!transcript.isFinished) throw failure("Transcription ended without completing", null)
    }

    private suspend fun MlKitSpeechRecognizer.stopQuietly() {
        coRunCatchingException { stopRecognition() }.onFailure { error ->
            log("Could not stop the transcription", error)
        }
    }

    /** Closing comes after the outcome, so a failure to close is only logged and does not change it. */
    private fun MlKitSpeechRecognizer.closeQuietly() {
        coRunCatchingException { close() }.onFailure { error ->
            log("Could not close the recogniser", error)
        }
    }

    /**
     * Turns a failure into a [TranscriptionException] with [toFailure]. Cancellation, and errors that
     * are not an [Exception] such as `OutOfMemoryError`, pass through as they are.
     */
    private fun <T> Flow<T>.catchFailures(toFailure: (Exception) -> TranscriptionException): Flow<T> = catch { cause ->
        throw when (cause) {
            is CancellationException -> cause
            is Exception -> toFailure(cause)
            else -> cause
        }
    }

    private fun downloadFailure(cause: Throwable): TranscriptionException = when {
        cause is TranscriptionException -> cause
        cause is GenAiException && cause.isNoInternet -> noConnection(cause)
        !speechRecognition.isNetworkAvailable() -> noConnection(cause)
        else -> failure("The language download failed", cause)
    }

    private fun noConnection(cause: Throwable): TranscriptionException =
        TranscriptionException.NoConnection().also { log("The language download failed without a network", cause) }

    private fun failure(message: String, cause: Throwable?): TranscriptionException {
        if (cause is TranscriptionException) return cause
        log(message, cause)
        return TranscriptionException.Failed(cause?.let(::MlKitFailure))
    }

    /** Logs only the error codes or the error class: ML Kit's messages are not checked for content. */
    private fun log(message: String, cause: Throwable?) {
        val details = cause?.let { failure -> ": ${MlKitFailure.describe(failure)}" }.orEmpty()
        CoreLogger.w(LogTag.AUDIO_RECORDING, "$message$details")
    }

    private fun progressOf(bytesDownloaded: Long, bytesToDownload: Long): Percentage? =
        if (bytesToDownload > 0) Percentage(bytesDownloaded.toFloat() / bytesToDownload) else null

    /**
     * The transcript so far: final segments add up, and a partial segment replaces the previous partial
     * one until a final segment takes its place.
     */
    private inner class Transcript {
        private val finalSegments = mutableListOf<String>()
        private var partialSegment = ""
        var isFinished = false
            private set
        private val text: String
            get() = (finalSegments + partialSegment).map(String::trim).filter(String::isNotEmpty).joinToString(" ")

        /**
         * The progress to emit for [response], if any. An error response fails the transcription,
         * except that no speech in a recording where nothing was recognised finishes it empty.
         */
        fun add(response: SpeechRecognizerResponse): TranscriptionProgress? = when (response) {
            is SpeechRecognizerResponse.PartialTextResponse -> {
                partialSegment = response.text
                TranscriptionProgress.Transcribing(text)
            }
            is SpeechRecognizerResponse.FinalTextResponse -> {
                finalSegments += response.text
                partialSegment = ""
                TranscriptionProgress.Transcribing(text)
            }
            is SpeechRecognizerResponse.CompletedResponse -> finish()
            is SpeechRecognizerResponse.ErrorResponse ->
                if (response.e.isNoSpeech && text.isEmpty()) finish() else throw failure(FAILED, response.e)
            is SpeechRecognizerResponse.AudioLevelResponse -> null
        }

        private fun finish(): TranscriptionProgress {
            isFinished = true
            return TranscriptionProgress.Finished(text)
        }
    }

    private companion object {
        const val FAILED = "Transcription failed"
        const val NO_SPEECH_DETECTED = "ERROR_TYPE_NO_SPEECH_DETECTED"
        const val DOWNLOAD_SCHEDULED = "will be retried automatically"
        const val DOWNLOAD_NO_INTERNET = "END_REASON_NO_INTERNET_CONNECTION"
    }
}
