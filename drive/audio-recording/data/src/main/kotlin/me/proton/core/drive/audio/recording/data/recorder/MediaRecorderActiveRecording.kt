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

import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.proton.core.drive.audio.recording.domain.entity.ActiveRecording
import me.proton.core.drive.audio.recording.domain.entity.StopReason
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration

/**
 * A [MediaRecorder] that is recording into [file]. Once started, the recorder is used only under
 * [mutex] and on [coroutineContext]; its info and error callbacks arrive on the main thread and are
 * handed over to [scope], so the recorder is not touched on the main thread. An error reported while
 * the recorder is still starting can release it concurrently: the start then fails and cleans up, or
 * returns a recording that has already ended with [StopReason.ERROR].
 *
 * Once started, the recording also stops and is kept when the free space in [file]'s folder
 * ([usableSpace]) drops below [storageReserve], so that space filled by other writers ends it the
 * same way as reaching its own size limit, before the disk is full.
 */
@Suppress("LongParameterList")
internal class MediaRecorderActiveRecording(
    override val file: File,
    private val recorder: MediaRecorder,
    private val coroutineContext: CoroutineContext,
    private val levelInterval: Duration,
    private val storageCheckInterval: Duration,
    private val storageReserve: Long,
    private val usableSpace: () -> Long
) : ActiveRecording {

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + coroutineContext)
    private var state = State.RECORDING
    private val stopReason = MutableStateFlow<StopReason?>(null)

    override val level: Flow<Float> = flow {
        while (true) {
            val amplitude = mutex.withLock {
                if (state == State.RECORDING) {
                    coRunCatchingException { recorder.maxAmplitude }.getOrDefault(0)
                } else {
                    null
                }
            } ?: break
            emit((amplitude.toFloat() / MAX_AMPLITUDE).coerceIn(0F, 1F))
            delay(levelInterval)
        }
    }.flowOn(coroutineContext)

    override val stopped: Flow<StopReason> = stopReason.filterNotNull().take(1)

    /** The free storage check started by [monitorStorage]; it is cancelled when the recording ends. */
    var storageCheck: Job? = null
        private set

    override suspend fun stop(): Result<Unit> = withContext(coroutineContext) {
        mutex.withLock {
            if (state == State.RECORDING) {
                val result = coRunCatchingException { recorder.stop() }
                result.onFailure { error ->
                    CoreLogger.w(LogTag.AUDIO_RECORDING, "Could not stop recording: ${error.javaClass.simpleName}")
                }
                end(if (result.isSuccess) State.STOPPED else State.FAILED)
            }
            state.toResult()
        }
    }

    /** Deletes the recording without finishing it. Does nothing once the recording has ended. */
    suspend fun discard() = withContext(coroutineContext) {
        mutex.withLock {
            if (state == State.RECORDING) {
                end(State.FAILED)
            }
        }
    }

    /** Starts checking free storage; called once the recorder has started. */
    fun monitorStorage() {
        storageCheck = scope.launch {
            while (true) {
                delay(storageCheckInterval)
                mutex.withLock {
                    if (state == State.RECORDING && usableSpace() < storageReserve) {
                        CoreLogger.i(LogTag.AUDIO_RECORDING, "Storage is running out while recording")
                        stopOnStorageFull()
                    }
                }
            }
        }
    }

    fun onInfo(what: Int) {
        if (what != MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) return
        CoreLogger.i(LogTag.AUDIO_RECORDING, "Recording reached the storage limit")
        scope.launch {
            mutex.withLock {
                if (state == State.RECORDING) {
                    stopOnStorageFull()
                }
            }
        }
    }

    fun onError(what: Int, extra: Int) {
        CoreLogger.w(LogTag.AUDIO_RECORDING, "Recorder error what=$what extra=$extra")
        scope.launch {
            mutex.withLock {
                if (state == State.RECORDING) {
                    end(State.FAILED)
                    stopReason.value = StopReason.ERROR
                }
            }
        }
    }

    /** Must be called under [mutex] while recording. */
    private fun stopOnStorageFull() {
        val stopped = coRunCatchingException { recorder.stop() }.isSuccess
        end(if (stopped) State.STORAGE_FULL else State.FAILED)
        stopReason.value = if (stopped) StopReason.STORAGE_FULL else StopReason.ERROR
    }

    /** Must be called under [mutex], once. Releases the recorder and deletes [file] on failure. */
    private fun end(newState: State) {
        recorder.release()
        if (newState == State.FAILED) {
            file.delete()
        }
        state = newState
        scope.cancel()
    }

    private fun State.toResult(): Result<Unit> = when (this) {
        State.STOPPED, State.STORAGE_FULL -> Result.success(Unit)
        State.FAILED -> Result.failure(IOException("Recording failed"))
        State.RECORDING -> error("Recording has not ended")
    }

    private enum class State { RECORDING, STOPPED, STORAGE_FULL, FAILED }

    private companion object {
        const val MAX_AMPLITUDE = 32_767F
    }
}
