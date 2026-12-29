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

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Turns interleaved 16-bit PCM of any rate and channel count into mono 16-bit little-endian PCM at
 * [outputSampleRate], one decoder buffer after another. Channels are averaged and samples linearly
 * interpolated; the interpolation continues across buffers, so the output does not depend on how the
 * input is split.
 */
internal class PcmResampler(
    inputSampleRate: Int,
    private val channelCount: Int,
    outputSampleRate: Int = ML_KIT_SAMPLE_RATE
) {
    private val step: Double

    /** Where the next output sample lies, in input frames from the first frame of the next buffer. */
    private var position = 0.0

    /** The last frame of the previous buffer, at position -1. */
    private var previousFrame = 0f

    init {
        require(inputSampleRate > 0 && channelCount > 0 && outputSampleRate > 0) {
            "Invalid PCM format: $inputSampleRate Hz, $channelCount channels to $outputSampleRate Hz"
        }
        step = inputSampleRate.toDouble() / outputSampleRate
    }

    /** Resamples the first [size] interleaved samples of [samples], whole frames only. */
    fun resample(samples: ShortArray, size: Int = samples.size): ByteArray {
        require(size in 0..samples.size && size % channelCount == 0) { "Not whole frames: $size samples" }
        val frames = size / channelCount
        if (frames == 0) return ByteArray(0)
        val output = ByteArray((((frames - position) / step).toInt() + 2) * BYTES_PER_SAMPLE)
        var count = 0
        while (position <= frames - 1) {
            val index = floor(position).toInt()
            val from = if (index < 0) previousFrame else frame(samples, index)
            val to = if (index + 1 < frames) frame(samples, index + 1) else from
            val value = (from + (to - from) * (position - index).toFloat())
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output[count * BYTES_PER_SAMPLE] = value.toByte()
            output[count * BYTES_PER_SAMPLE + 1] = (value shr Byte.SIZE_BITS).toByte()
            count++
            position += step
        }
        position -= frames
        previousFrame = frame(samples, frames - 1)
        return output.copyOf(count * BYTES_PER_SAMPLE)
    }

    private fun frame(samples: ShortArray, index: Int): Float {
        if (channelCount == 1) return samples[index].toFloat()
        var sum = 0f
        for (channel in 0 until channelCount) sum += samples[index * channelCount + channel]
        return sum / channelCount
    }

    companion object {
        /** The rate of the 16-bit mono PCM that ML Kit's streaming mode reads by default. */
        const val ML_KIT_SAMPLE_RATE = 16_000
        const val BYTES_PER_SAMPLE = 2
    }
}
