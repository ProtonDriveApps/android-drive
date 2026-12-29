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

import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Holds back a stream of 16 kHz mono 16-bit PCM to [speed] times real time, as ML Kit's recogniser
 * reads it like a microphone and skips speech it cannot keep up with.
 */
internal class PcmPacer(
    speed: Double,
    private val timeSource: TimeSource = TimeSource.Monotonic
) {
    private val bytesPerSecond: Double
    private var start: TimeMark? = null
    private var bytesWritten = 0L

    init {
        require(speed > 0) { "Invalid transcription speed: $speed" }
        bytesPerSecond = PcmResampler.ML_KIT_SAMPLE_RATE * PcmResampler.BYTES_PER_SAMPLE * speed
    }

    /** Called after writing [size] bytes; suspends until the audio written so far is due. */
    suspend fun pace(size: Int) {
        val start = start ?: timeSource.markNow().also { mark -> start = mark }
        bytesWritten += size
        val ahead = (bytesWritten / bytesPerSecond).seconds - start.elapsedNow()
        if (ahead.isPositive()) delay(ahead)
    }
}
