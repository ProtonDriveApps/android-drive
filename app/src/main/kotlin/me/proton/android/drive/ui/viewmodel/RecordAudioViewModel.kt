/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.ui.viewmodel

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.proton.core.drive.audio.recording.domain.entity.AudioRecording
import me.proton.core.drive.audio.recording.domain.entity.StopReason
import me.proton.core.drive.audio.recording.domain.usecase.DiscardAudioRecording
import me.proton.core.drive.audio.recording.domain.usecase.StartAudioRecording
import me.proton.core.drive.audio.recording.presentation.effect.RecordAudioEffect
import me.proton.core.drive.audio.recording.presentation.extension.toElapsedText
import me.proton.core.drive.audio.recording.presentation.viewevent.RecordAudioViewEvent
import me.proton.core.drive.audio.recording.presentation.viewstate.RecordAudioViewState
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.StopWatch
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.presentation.app.AppLifecycleProvider
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import me.proton.core.drive.i18n.R as I18N

/**
 * Records audio from the moment the screen is created.
 *
 * - The recording stops and is kept on Stop, when the app goes to the background and when storage
 *   runs out; it is deleted when the user confirms discarding it or when it fails.
 * - Stopping and discarding run on the application scope, so they complete even if this view model
 *   is cleared meanwhile.
 * - The activity saves its state only when it stops, and a recording running then is always stopped
 *   and kept, by the leave or by [onCleared]. So a recording restored from the saved state, after
 *   process death or when the activity was destroyed, goes on to the Save screen. A state saved while
 *   the recorder was starting closes the screen instead: that recording was kept or discarded
 *   without it, and the user did not ask for a new one.
 * - Effects are buffered until the screen collects them, so none is lost while the screen is being
 *   recreated.
 */
@Suppress("TooManyFunctions", "LongParameterList")
@HiltViewModel
class RecordAudioViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val appContext: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    appLifecycleProvider: AppLifecycleProvider,
    private val startAudioRecording: StartAudioRecording,
    private val discardAudioRecording: DiscardAudioRecording,
    private val broadcastMessages: BroadcastMessages,
    private val stopWatch: StopWatch,
    private val configurationProvider: ConfigurationProvider
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    private val folderId = FolderId(
        shareId = ShareId(userId, savedStateHandle.require(KEY_SHARE_ID)),
        id = savedStateHandle.require(KEY_FOLDER_ID)
    )
    private val state = MutableStateFlow<State>(State.Starting)
    private val elapsed = MutableStateFlow(Duration.ZERO)
    private val level = MutableStateFlow(0F)
    private val levelHistory = MutableStateFlow(LevelHistory(emptyList(), 0L))
    private val showDiscardConfirmation = MutableStateFlow(false)
    /**
     * A channel rather than the usual `SharedFlow`: an effect is sent when it happens, also while the
     * screen is not collecting, as during a recreation or right after process death, and it must
     * reach the screen exactly once when it collects again.
     */
    private val effects = Channel<RecordAudioEffect>(Channel.BUFFERED)
    private var leaveRequested = false
    private var discardRequested = false
    private var elapsedJob: Job? = null

    val effect: Flow<RecordAudioEffect> = effects.receiveAsFlow()

    val initialViewState = RecordAudioViewState(
        elapsed = Duration.ZERO.toElapsedText(),
        level = 0F,
        isRecording = false,
        showDiscardConfirmation = false
    )

    val viewState: Flow<RecordAudioViewState> = combine(
        state,
        elapsed,
        level,
        showDiscardConfirmation,
        levelHistory
    ) { state, elapsed, level, showDiscardConfirmation, levelHistory ->
        val isRecording = state is State.Recording
        RecordAudioViewState(
            elapsed = elapsed.toElapsedText(),
            level = if (isRecording) level else 0F,
            isRecording = isRecording,
            showDiscardConfirmation = showDiscardConfirmation && isRecording,
            levels = levelHistory.levels,
            levelCount = levelHistory.count
        )
    }

    val viewEvent: RecordAudioViewEvent = object : RecordAudioViewEvent {
        override val onStop = { stop() }
        override val onClose = { onClose() }
        override val onConfirmDiscard = { onConfirmDiscard() }
        override val onDismissDiscard = { showDiscardConfirmation.value = false }
    }

    init {
        val savedFile = savedStateHandle.get<String>(KEY_FILE)
        when {
            savedFile != null -> restore(File(savedFile), savedStateHandle.get<String>(KEY_BASENAME).orEmpty())
            savedStateHandle.get<Boolean>(KEY_START_REQUESTED) == true -> {
                state.value = State.Ended
                send(RecordAudioEffect.Close)
            }
            else -> {
                savedStateHandle[KEY_START_REQUESTED] = true
                start()
            }
        }
        viewModelScope.launch {
            appLifecycleProvider.state
                .filter { appState -> appState == AppLifecycleProvider.State.Background }
                .collect { onLeave() }
        }
    }

    private fun start() {
        viewModelScope.launch {
            startAudioRecording(userId)
                .onSuccess { recording -> onStarted(recording) }
                .onFailure { error ->
                    CoreLogger.w(LogTag.AUDIO_RECORDING, "Recording did not start: ${error.javaClass.simpleName}")
                    fail(file = null)
                }
        }
    }

    private fun onStarted(recording: AudioRecording) {
        val file = recording.recording.file
        if (discardRequested) {
            state.value = State.Ended
            launchCleanup { discard(recording, file) }
            return
        }
        savedStateHandle[KEY_FILE] = file.path
        savedStateHandle[KEY_BASENAME] = recording.basename
        state.value = State.Recording(recording)
        stopWatch.start()
        elapsedJob = viewModelScope.launch {
            while (true) {
                elapsed.value = stopWatch.getElapsedTimeInMs().milliseconds
                delay(ELAPSED_INTERVAL)
            }
        }
        viewModelScope.launch {
            recording.recording.level.collect { value ->
                level.value = value
                levelHistory.update { history ->
                    LevelHistory(
                        levels = (history.levels + value).takeLast(configurationProvider.audioRecordingWaveformLevels),
                        count = history.count + 1
                    )
                }
            }
        }
        viewModelScope.launch {
            val reason = recording.recording.stopped.first()
            onStoppedByRecorder(recording, reason)
        }
        if (leaveRequested) {
            stop()
        }
    }

    private fun restore(file: File, basename: String) {
        // The state was saved when the activity stopped, and the recording was stopped and kept after
        // that. A stop that failed deleted the file; the Save screen reports a missing recording.
        state.value = State.Finished
        send(RecordAudioEffect.NavigateToSave(folderId, file, basename))
    }

    private fun stop() {
        val recording = (state.value as? State.Recording)?.recording ?: return
        state.value = State.Stopping
        launchCleanup {
            recording.recording.stop()
                .onSuccess { finish(recording) }
                .onFailure { fail(recording.recording.file) }
        }
    }

    private fun onStoppedByRecorder(recording: AudioRecording, reason: StopReason) {
        if (state.value !is State.Recording) return
        when (reason) {
            StopReason.STORAGE_FULL -> {
                broadcast(I18N.string.audio_recording_storage_full)
                finish(recording)
            }
            StopReason.ERROR -> fail(recording.recording.file)
        }
    }

    private fun finish(recording: AudioRecording) {
        stopTicking()
        state.value = State.Finished
        send(RecordAudioEffect.NavigateToSave(folderId, recording.recording.file, recording.basename))
    }

    private fun fail(file: File?) {
        stopTicking()
        state.value = State.Ended
        broadcast(I18N.string.audio_recording_failed)
        if (file != null) {
            launchCleanup { discardAudioRecording(userId, file) }
        }
        send(RecordAudioEffect.Close)
    }

    private fun onClose() {
        when (state.value) {
            is State.Recording -> showDiscardConfirmation.value = true
            State.Starting -> {
                discardRequested = true
                send(RecordAudioEffect.Close)
            }
            State.Stopping, State.Finished, State.Ended -> Unit
        }
    }

    private fun onConfirmDiscard() {
        showDiscardConfirmation.value = false
        val recording = (state.value as? State.Recording)?.recording ?: return
        stopTicking()
        state.value = State.Ended
        launchCleanup { discard(recording, recording.recording.file) }
        send(RecordAudioEffect.Close)
    }

    private suspend fun discard(recording: AudioRecording, file: File) {
        recording.recording.stop()
        discardAudioRecording(userId, file)
    }

    private fun onLeave() {
        when (state.value) {
            is State.Recording -> stop()
            State.Starting -> leaveRequested = true
            State.Stopping, State.Finished, State.Ended -> Unit
        }
    }

    private fun send(effect: RecordAudioEffect) {
        effects.trySend(effect)
    }

    /** Runs work that must complete even if this view model is cleared, on the main thread. */
    private fun launchCleanup(block: suspend () -> Unit) {
        applicationScope.launch(Dispatchers.Main.immediate) { block() }
    }

    private fun stopTicking() {
        elapsedJob?.cancel()
        elapsedJob = null
        stopWatch.stop()
    }

    private fun broadcast(@StringRes messageResId: Int) {
        broadcastMessages(
            userId = userId,
            message = appContext.getString(messageResId),
            type = BroadcastMessage.Type.ERROR
        )
    }

    override fun onCleared() {
        // A recording still running when the screen goes away must not keep the microphone open; it is
        // stopped and kept. If the activity is recreated from its saved state, the restored screen goes
        // on to Save; otherwise the abandoned recordings cleanup removes it later.
        val recording = (state.value as? State.Recording)?.recording ?: return
        launchCleanup { recording.recording.stop() }
    }

    private sealed interface State {
        data object Starting : State
        data class Recording(val recording: AudioRecording) : State
        data object Stopping : State
        data object Finished : State
        data object Ended : State
    }

    /** The latest levels, and how many were sampled, so a repeated level still moves the waveform on. */
    private data class LevelHistory(val levels: List<Float>, val count: Long)

    companion object {
        const val KEY_SHARE_ID = "shareId"
        const val KEY_FOLDER_ID = "folderId"
        private const val KEY_FILE = "recordingFile"
        private const val KEY_BASENAME = "recordingBasename"
        private const val KEY_START_REQUESTED = "recordingStartRequested"
        private val ELAPSED_INTERVAL = 250.milliseconds
    }
}
