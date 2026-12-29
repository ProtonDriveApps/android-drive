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

package me.proton.core.drive.audio.recording.data.recorder

import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.proton.core.drive.audio.recording.domain.entity.ActiveRecording
import me.proton.core.drive.audio.recording.domain.provider.AudioRecorder
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext

/**
 * Records mono AAC in MPEG-4 with the platform [MediaRecorder]. Every call to a recorder runs on
 * [coroutineContext], never on the main thread; once it has started, under the recording's lock.
 */
class MediaRecorderAudioRecorder internal constructor(
    private val context: Context,
    private val configurationProvider: ConfigurationProvider,
    private val coroutineContext: CoroutineContext,
    private val createMediaRecorder: () -> MediaRecorder,
    private val usableSpace: (File) -> Long
) : AudioRecorder {

    override val isAvailable: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    @Inject
    constructor(
        @ApplicationContext context: Context,
        configurationProvider: ConfigurationProvider
    ) : this(
        context = context,
        configurationProvider = configurationProvider,
        coroutineContext = Dispatchers.IO,
        createMediaRecorder = { newMediaRecorder(context) },
        usableSpace = { folder -> folder.usableSpace }
    )

    override suspend fun start(file: File): Result<ActiveRecording> {
        var startedRecording: MediaRecorderActiveRecording? = null
        val result = try {
            coRunCatchingException(coroutineContext) {
                startRecording(file).also { recording -> startedRecording = recording }
            }
        } catch (e: CancellationException) {
            // The recorder may have started just as the caller was cancelled; nobody receives it then,
            // so it must not keep recording.
            startedRecording?.let { recording -> withContext(NonCancellable) { recording.discard() } }
            throw e
        }
        return result.onFailure { error ->
            // The message of a recorder exception can contain the file path, so only its type is logged.
            CoreLogger.w(LogTag.AUDIO_RECORDING, "Could not start recording: ${error.javaClass.simpleName}")
        }
    }

    private fun startRecording(file: File): MediaRecorderActiveRecording {
        val folder = requireNotNull(file.parentFile) { "No folder" }
        val storageReserve = configurationProvider.audioRecordingStorageReserve.value
        val maxFileSize = usableSpace(folder) - storageReserve
        if (maxFileSize <= 0) {
            throw IOException("Not enough storage to record")
        }
        val recorder = createMediaRecorder()
        val recording = MediaRecorderActiveRecording(
            file = file,
            recorder = recorder,
            coroutineContext = coroutineContext,
            levelInterval = configurationProvider.audioRecordingLevelInterval,
            storageCheckInterval = configurationProvider.audioRecordingStorageCheckInterval,
            storageReserve = storageReserve,
            usableSpace = { usableSpace(folder) }
        )
        var started = false
        try {
            recorder.configure(file, maxFileSize, recording)
            recorder.prepare()
            recorder.start()
            started = true
        } finally {
            if (!started) {
                recorder.release()
                file.delete()
            }
        }
        recording.monitorStorage()
        return recording
    }

    private fun MediaRecorder.configure(
        file: File,
        maxFileSize: Long,
        recording: MediaRecorderActiveRecording
    ) {
        setAudioSource(MediaRecorder.AudioSource.MIC)
        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setAudioChannels(CHANNELS)
        setAudioSamplingRate(SAMPLING_RATE)
        setAudioEncodingBitRate(ENCODING_BIT_RATE)
        setMaxFileSize(maxFileSize)
        setOutputFile(file)
        setOnInfoListener { _, what, _ -> recording.onInfo(what) }
        setOnErrorListener { _, what, extra -> recording.onError(what, extra) }
    }

    private companion object {
        const val CHANNELS = 1
        const val SAMPLING_RATE = 44_100
        const val ENCODING_BIT_RATE = 128_000
    }
}

internal fun newMediaRecorder(context: Context): MediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    MediaRecorder(context)
} else {
    @Suppress("DEPRECATION")
    MediaRecorder()
}
