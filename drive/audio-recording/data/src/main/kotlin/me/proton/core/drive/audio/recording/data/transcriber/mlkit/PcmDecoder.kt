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

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.time.Duration

/**
 * Decodes the first audio track of a file, for example the app's AAC recordings, into the 16 kHz
 * mono 16-bit little-endian PCM that ML Kit's streaming mode reads.
 */
internal object PcmDecoder {

    /**
     * Hands [audio] to [onPcm] as PCM, one decoded buffer at a time; stops when cancelled, which it
     * checks at least every [timeout] while it waits for the decoder.
     */
    suspend fun decode(
        audio: File,
        timeout: Duration,
        onPcm: suspend (ByteArray) -> Unit
    ) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(audio.path)
            val track = (0 until extractor.trackCount).firstOrNull { track ->
                extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: throw IOException("No audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                Decoding(extractor, codec, timeout.inWholeMicroseconds, onPcm).run()
            } finally {
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    private class Decoding(
        private val extractor: MediaExtractor,
        private val codec: MediaCodec,
        private val timeoutUs: Long,
        private val onPcm: suspend (ByteArray) -> Unit
    ) {
        private val info = MediaCodec.BufferInfo()
        private var resampler: PcmResampler? = null
        private var samples = ShortArray(0)
        private var isInputDone = false

        suspend fun run() {
            do {
                currentCoroutineContext().ensureActive()
                if (!isInputDone) queueInput()
            } while (!drainOutput())
        }

        private fun queueInput() {
            val index = codec.dequeueInputBuffer(timeoutUs)
            if (index < 0) return
            val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(index)), 0)
            if (size < 0) {
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                isInputDone = true
            } else {
                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                extractor.advance()
            }
        }

        /** Hands on one decoded buffer, if there is one; returns true at the end of the stream. */
        private suspend fun drainOutput(): Boolean {
            val index = codec.dequeueOutputBuffer(info, timeoutUs)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) resampler = resamplerFor(codec.outputFormat)
            if (index < 0) return false
            val size = if (info.size > 0) copySamples(requireNotNull(codec.getOutputBuffer(index))) else 0
            val isEndOfStream = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            codec.releaseOutputBuffer(index, false)
            if (size > 0) {
                val current = resampler ?: resamplerFor(codec.outputFormat).also { resampler = it }
                val pcm = current.resample(samples, size)
                if (pcm.isNotEmpty()) onPcm(pcm)
            }
            return isEndOfStream
        }

        private fun copySamples(buffer: ByteBuffer): Int {
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
            val size = shorts.remaining()
            if (samples.size < size) samples = ShortArray(size)
            shorts.get(samples, 0, size)
            return size
        }

        private fun resamplerFor(format: MediaFormat): PcmResampler {
            if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                val encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                if (encoding != AudioFormat.ENCODING_PCM_16BIT) throw IOException("Unsupported PCM encoding $encoding")
            }
            return PcmResampler(
                inputSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            )
        }
    }
}
