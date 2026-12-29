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

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.SpeechRecognition
import com.google.mlkit.genai.speechrecognition.SpeechRecognizer
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import com.google.mlkit.genai.speechrecognition.speechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.speechRecognizerRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration

/** ML Kit's speech recognition in Basic mode, without word timing. */
internal class DefaultMlKitSpeechRecognition(
    private val context: Context,
    private val configurationProvider: ConfigurationProvider
) : MlKitSpeechRecognition {

    override val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * A network with internet access over a transport other than a VPN. A VPN also reports the
     * transports of the networks it runs on; an always-on VPN stays connected and validated, with
     * internet access, when the device has no network under it.
     */
    override fun isNetworkAvailable(): Boolean {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (0..MAX_TRANSPORT).any { transport ->
                transport != NetworkCapabilities.TRANSPORT_VPN && capabilities.hasTransport(transport)
            }
    }

    override fun getClient(languageTag: String): MlKitSpeechRecognizer = DefaultMlKitSpeechRecognizer(
        recognizer = SpeechRecognition.getClient(
            speechRecognizerOptions {
                locale = Locale.forLanguageTag(languageTag)
                preferredMode = SpeechRecognizerOptions.Mode.MODE_BASIC
            }
        ),
        speed = configurationProvider.audioTranscriptionSpeed,
        decoderTimeout = configurationProvider.audioTranscriptionDecoderTimeout
    )

    private companion object {
        /** Transports are probed one by one, their list is not public API; a network keeps them in a long. */
        const val MAX_TRANSPORT = 63
    }
}

internal class DefaultMlKitSpeechRecognizer(
    private val recognizer: SpeechRecognizer,
    private val speed: Double,
    private val decoderTimeout: Duration
) : MlKitSpeechRecognizer {

    override suspend fun checkStatus(): Int = recognizer.checkStatus()

    override fun download(): Flow<DownloadStatus> = recognizer.download()

    /**
     * Streams [audio], decoded to 16 kHz PCM, through a pipe at [speed] times real time: on a Pixel 6
     * with Android 16, ML Kit 1.0.0-alpha2 recognises nothing in a whole file (`AudioSource.fromFile`,
     * any format), while streaming recognises the same audio as long as it is not fed faster than the
     * recogniser keeps up with.
     */
    override fun startRecognition(audio: File): Flow<SpeechRecognizerResponse> = flow {
        val (readSide, writeSide) = ParcelFileDescriptor.createPipe()
        val hasEnded = AtomicBoolean(false)
        coroutineScope {
            launch(Dispatchers.IO) { writePcm(audio, writeSide, hasEnded) }
            AudioSource.fromPfd(readSide, AudioSource.Mode.STREAMING).use { source ->
                try {
                    emitAll(recognizer.startRecognition(speechRecognizerRequest { audioSource = source }))
                } finally {
                    hasEnded.set(true)
                    // Unblocks a write the recogniser no longer reads.
                    writeSide.close()
                }
            }
        }
    }

    override suspend fun stopRecognition() = recognizer.stopRecognition()

    override fun close() = recognizer.close()

    /**
     * Closing [writeSide] after the whole audio ends the recognition. On a failure it stays open, so
     * the recogniser does not take the audio so far for the whole of it before the failure cancels it.
     */
    private suspend fun writePcm(
        audio: File,
        writeSide: ParcelFileDescriptor,
        hasEnded: AtomicBoolean
    ) {
        val output = FileOutputStream(writeSide.fileDescriptor)
        val pacer = PcmPacer(speed)
        try {
            PcmDecoder.decode(audio, decoderTimeout) { pcm ->
                output.write(pcm)
                pacer.pace(pcm.size)
            }
        } catch (e: IOException) {
            if (hasEnded.get()) return
            throw e
        }
        writeSide.close()
    }
}
