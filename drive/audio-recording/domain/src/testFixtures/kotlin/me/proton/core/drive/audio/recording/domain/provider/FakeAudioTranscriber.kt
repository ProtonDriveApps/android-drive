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

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionException
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionProgress
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration

/**
 * An [AudioTranscriber] for tests: [getLanguages] returns [languages], or throws [languagesCancellation]
 * (the only exception the contract lets it throw), and every [transcribe] plays [steps] in order. It
 * records each transcription in [transcriptions] and each cancelled collection in [cancellations], once
 * it has stopped: a cancelled transcription takes [stopDuration] to stop, as an engine releasing its
 * resources does.
 */
class FakeAudioTranscriber(
    var languages: List<TranscriptionLanguage> = emptyList(),
    steps: List<Step> = listOf(
        Step.Emit(TranscriptionProgress.Transcribing("")),
        Step.Emit(TranscriptionProgress.Finished(""))
    )
) : AudioTranscriber {

    /**
     * The script of every transcription. Like a real engine, it can only emit in the contract's order
     * and must end with `Finished`, a failure or a hold, so setting another one fails. A transcription
     * of a language that was not on the device also fails, before it is recorded, if the script
     * finishes without a `Transcribing`.
     */
    var steps: List<Step> = steps.inContractOrder()
        set(value) {
            field = value.inContractOrder()
        }
    var languagesCancellation: CancellationException? = null
    var stopDuration: Duration = Duration.ZERO
    val transcriptions = mutableListOf<Transcription>()
    var cancellations = 0
        private set

    override suspend fun getLanguages(): List<TranscriptionLanguage> {
        languagesCancellation?.let { cancellation -> throw cancellation }
        return languages
    }

    override fun transcribe(audio: File, language: TranscriptionLanguage): Flow<TranscriptionProgress> = flow {
        require(language.isOnDevice || steps.saysWhenTranscribingStarts()) {
            "A language that was not on the device gets a Transcribing before Finished: $steps"
        }
        transcriptions += Transcription(audio, language)
        try {
            steps.forEach { step ->
                when (step) {
                    is Step.Emit -> emit(step.progress)
                    is Step.Fail -> throw step.exception
                    Step.Hold -> awaitCancellation()
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { delay(stopDuration) }
            cancellations += 1
            throw e
        }
    }

    private fun List<Step>.inContractOrder(): List<Step> = apply {
        val last = lastOrNull()
        val endsWithFinished = (last as? Step.Emit)?.progress is TranscriptionProgress.Finished
        require(last is Step.Fail || last == Step.Hold || endsWithFinished) {
            "A transcription ends with Finished, a failure or a hold: $this"
        }
        val progress = dropLast(1).map { step ->
            require(step is Step.Emit) { "Only the last step can fail or hold: $this" }
            step.progress
        }
        require(progress.none { item -> item is TranscriptionProgress.Finished }) {
            "Finished comes once and last: $this"
        }
        require(
            progress.dropWhile { item -> item is TranscriptionProgress.Downloading }
                .none { item -> item is TranscriptionProgress.Downloading }
        ) {
            "Downloading comes before any Transcribing: $this"
        }
        require(
            !endsWithFinished ||
                progress.none { item -> item is TranscriptionProgress.Downloading } ||
                progress.any { item -> item is TranscriptionProgress.Transcribing }
        ) {
            "Transcribing comes between a download and Finished: $this"
        }
    }

    private fun List<Step>.saysWhenTranscribingStarts(): Boolean {
        val progress = mapNotNull { step -> (step as? Step.Emit)?.progress }
        return progress.none { item -> item is TranscriptionProgress.Finished } ||
            progress.any { item -> item is TranscriptionProgress.Transcribing }
    }

    data class Transcription(val audio: File, val language: TranscriptionLanguage)

    sealed interface Step {
        /** Emits [progress]. */
        data class Emit(val progress: TranscriptionProgress) : Step

        /** Fails the transcription with [exception]. */
        data class Fail(val exception: TranscriptionException) : Step

        /** Suspends until the collector is cancelled. */
        data object Hold : Step
    }
}
