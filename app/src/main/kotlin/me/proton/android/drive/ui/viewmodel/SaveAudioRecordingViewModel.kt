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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.android.drive.extension.getDefaultMessage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionException
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguage
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionLanguages
import me.proton.core.drive.audio.recording.domain.entity.TranscriptionProgress
import me.proton.core.drive.audio.recording.domain.entity.UploadNotStartedException
import me.proton.core.drive.audio.recording.domain.usecase.DiscardAudioRecording
import me.proton.core.drive.audio.recording.domain.usecase.GetTranscriptionLanguages
import me.proton.core.drive.audio.recording.domain.usecase.HasAudioRecording
import me.proton.core.drive.audio.recording.domain.usecase.TranscribeAudioRecording
import me.proton.core.drive.audio.recording.domain.usecase.UploadAudioRecording
import me.proton.core.drive.audio.recording.presentation.effect.SaveAudioRecordingEffect
import me.proton.core.drive.audio.recording.presentation.viewevent.SaveAudioRecordingViewEvent
import me.proton.core.drive.audio.recording.presentation.viewstate.SaveAudioRecordingViewState
import me.proton.core.drive.audio.recording.presentation.viewstate.TextOptionViewState
import me.proton.core.drive.audio.recording.presentation.viewstate.TranscriptViewState
import me.proton.core.drive.base.domain.coroutines.ApplicationScope
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.base.domain.usecase.BroadcastMessages
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.base.presentation.extension.currentLocale
import me.proton.core.drive.base.presentation.extension.require
import me.proton.core.drive.base.presentation.viewmodel.UserViewModel
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.InvalidLinkName
import me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.util.kotlin.CoreLogger
import java.io.File
import java.util.Locale
import javax.inject.Inject
import me.proton.core.drive.i18n.R as I18N

/**
 * Names a kept recording and hands it to the upload, or discards it.
 *
 * - The name, the selection and the language picked are kept in the saved state, so they survive
 *   process death. The transcript is not: a screen restored with Text selected transcribes again.
 * - Text is offered once the languages the device can transcribe are known, and only if there are
 *   any. Selecting it transcribes the recording in the chosen language, at most one transcription at a
 *   time; deselecting it stops a running one and keeps a finished one for a new selection. Another
 *   language transcribes again and replaces the transcript, edits included. Done needs a finished
 *   transcript that is not blank when Text is selected, and uploads it as edited.
 * - A recording that is no longer on the device (a stop that failed while the app was away, or the
 *   abandoned recordings cleanup) is reported as failed and closes the screen, when the screen opens
 *   and when Done fails. Done is marked in the saved state when it is tapped, so a screen restored
 *   after the recording was handed to the upload closes without reporting a failure.
 * - A discard runs on the application scope, so it completes even if this view model is cleared.
 * - Effects are buffered until the screen collects them, as on the Record screen.
 */
@Suppress("LongParameterList")
@HiltViewModel
class SaveAudioRecordingViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val appContext: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val hasAudioRecording: HasAudioRecording,
    private val getTranscriptionLanguages: GetTranscriptionLanguages,
    private val transcribeAudioRecording: TranscribeAudioRecording,
    private val uploadAudioRecording: UploadAudioRecording,
    private val discardAudioRecording: DiscardAudioRecording,
    private val broadcastMessages: BroadcastMessages,
    private val configurationProvider: ConfigurationProvider
) : ViewModel(), UserViewModel by UserViewModel(savedStateHandle) {

    private val folderId = FolderId(
        shareId = ShareId(userId, savedStateHandle.require(KEY_SHARE_ID)),
        id = savedStateHandle.require(KEY_FOLDER_ID)
    )
    private val file = File(savedStateHandle.require<String>(KEY_FILE))
    private val name = savedStateHandle.getStateFlow(KEY_NAME, savedStateHandle.require<String>(KEY_BASENAME))
    private val isAudioSelected = savedStateHandle.getStateFlow(KEY_AUDIO_SELECTED, true)
    private val isTextSelected = savedStateHandle.getStateFlow(KEY_TEXT_SELECTED, false)
    private val languageTag = savedStateHandle.getStateFlow<String?>(KEY_LANGUAGE, null)

    /** Null while the languages are being checked. */
    private val languages = MutableStateFlow<TranscriptionLanguages?>(null)
    private val transcript = MutableStateFlow<TranscriptViewState>(TranscriptViewState.Idle)
    private val isUploadInProgress = MutableStateFlow(false)
    private val showDiscardConfirmation = MutableStateFlow(false)
    private val showLanguagePicker = MutableStateFlow(false)
    private var transcription: Job? = null
    private val text = combine(languages, isTextSelected, languageTag, transcript, ::TextState)
    private val dialogs = combine(showDiscardConfirmation, showLanguagePicker, ::Dialogs)

    /**
     * A channel rather than the usual `SharedFlow`: [SaveAudioRecordingEffect.Close] is sent by the check
     * when the screen opens and after Done, possibly before the screen collects or while it is being
     * recreated, and must reach it once when it collects. A dropped Close after Done would leave the
     * screen with Done and Close both disabled.
     */
    private val effects = Channel<SaveAudioRecordingEffect>(Channel.BUFFERED)

    val effect: Flow<SaveAudioRecordingEffect> = effects.receiveAsFlow()

    /** The current state, for the first frame of a screen that attaches, also after a recreation. */
    val initialViewState: SaveAudioRecordingViewState
        get() = viewState(
            name = name.value,
            isAudioSelected = isAudioSelected.value,
            text = currentText,
            isUploadInProgress = isUploadInProgress.value,
            dialogs = Dialogs(showDiscardConfirmation.value, showLanguagePicker.value)
        )

    val viewState: Flow<SaveAudioRecordingViewState> = combine(
        name,
        isAudioSelected,
        text,
        isUploadInProgress,
        dialogs,
        ::viewState
    )

    private val currentText: TextState
        get() = TextState(languages.value, isTextSelected.value, languageTag.value, transcript.value)

    val viewEvent: SaveAudioRecordingViewEvent = object : SaveAudioRecordingViewEvent {
        override val onNameChanged = { value: String -> savedStateHandle[KEY_NAME] = value }
        override val onAudioToggled = { savedStateHandle[KEY_AUDIO_SELECTED] = !isAudioSelected.value }
        override val onTextToggled = { onTextToggled() }
        override val onLanguageClicked = { onLanguageClicked() }
        override val onLanguageSelected = { locale: Locale -> onLanguageSelected(locale) }
        override val onDismissLanguagePicker = { showLanguagePicker.value = false }
        override val onTranscriptChanged = { text: String -> onTranscriptChanged(text) }
        override val onRetryTranscription = { onRetryTranscription() }
        override val onDone = { onDone() }
        override val onClose = { onClose() }
        override val onConfirmDiscard = { onConfirmDiscard() }
        override val onDismissDiscard = { showDiscardConfirmation.value = false }
    }

    init {
        viewModelScope.launch {
            if (isRecordingGone()) {
                if (savedStateHandle.get<Boolean>(KEY_DONE_REQUESTED) != true) {
                    broadcast(appContext.getString(I18N.string.audio_recording_failed))
                }
                // Otherwise the recording was handed to the upload before the screen was restored.
                effects.trySend(SaveAudioRecordingEffect.Close)
            } else {
                loadLanguages()
            }
        }
    }

    /** If the check itself fails, the screen stays: Done reports any problem with the file. */
    private suspend fun isRecordingGone() = hasAudioRecording(userId, file).getOrDefault(true).not()

    private fun viewState(
        name: String,
        isAudioSelected: Boolean,
        text: TextState,
        isUploadInProgress: Boolean,
        dialogs: Dialogs
    ) = SaveAudioRecordingViewState(
        name = name,
        isAudioSelected = isAudioSelected,
        text = text.toViewState(),
        isDoneEnabled = name.isNotBlank() && outputs(isAudioSelected, text) != null && !isUploadInProgress,
        isUploadInProgress = isUploadInProgress,
        showDiscardConfirmation = dialogs.showDiscardConfirmation,
        showLanguagePicker = dialogs.showLanguagePicker
    )

    private fun TextState.toViewState(): TextOptionViewState {
        val languages = languages ?: return TextOptionViewState.Loading
        val language = languages.chosen(languageTag) ?: return TextOptionViewState.Hidden
        return TextOptionViewState.Shown(
            isSelected = isSelected,
            language = language.locale,
            languages = languages.languages.map { item -> item.locale },
            transcript = transcript
        )
    }

    /**
     * What Done uploads, or null when it cannot upload. Text counts as selected unless the device cannot
     * transcribe, so a screen restored with Text selected waits for the languages and the transcript.
     */
    private fun outputs(isAudioSelected: Boolean, text: TextState): Outputs? {
        val isTextSelected = text.isSelected && text.languages?.languages?.isEmpty() != true
        if (!isTextSelected) return Outputs(includeAudio = true, transcript = null).takeIf { isAudioSelected }
        val edited = (text.transcript as? TranscriptViewState.Editable)?.text?.takeIf { it.isNotBlank() }
        return edited?.let { Outputs(includeAudio = isAudioSelected, transcript = edited) }
    }

    /** The language picked on this screen, else the preselected one; null only when there is none. */
    private fun TranscriptionLanguages.chosen(languageTag: String?): TranscriptionLanguage? =
        languages.firstOrNull { language -> language.locale.toLanguageTag() == languageTag } ?: preselected

    private suspend fun loadLanguages() {
        val loaded = getTranscriptionLanguages(userId, appContext.currentLocale)
            .onFailure { error ->
                CoreLogger.w(
                    LogTag.AUDIO_RECORDING,
                    "Transcription languages not checked: ${error.javaClass.simpleName}"
                )
            }
            .getOrDefault(TranscriptionLanguages(languages = emptyList(), preselected = null))
        languages.value = loaded
        if (isTextSelected.value && loaded.languages.isNotEmpty()) {
            transcribe()
        }
    }

    private fun onTextToggled() {
        if (languages.value?.languages.isNullOrEmpty()) return
        val isSelected = !isTextSelected.value
        savedStateHandle[KEY_TEXT_SELECTED] = isSelected
        when {
            !isSelected -> stopTranscription()
            transcript.value == TranscriptViewState.Idle -> transcribe()
        }
    }

    private fun onLanguageClicked() {
        if (!languages.value?.languages.isNullOrEmpty()) {
            showLanguagePicker.value = true
        }
    }

    private fun onLanguageSelected(locale: Locale) {
        showLanguagePicker.value = false
        val available = languages.value ?: return
        val language = available.languages.firstOrNull { item -> item.locale == locale } ?: return
        if (language == available.chosen(languageTag.value)) return
        savedStateHandle[KEY_LANGUAGE] = locale.toLanguageTag()
        stopTranscription()
        transcript.value = TranscriptViewState.Idle
        if (isTextSelected.value) {
            transcribe()
        }
    }

    private fun onTranscriptChanged(text: String) {
        if (transcript.value is TranscriptViewState.Editable) {
            transcript.value = TranscriptViewState.Editable(text)
        }
    }

    private fun onRetryTranscription() {
        if (isTextSelected.value && transcript.value is TranscriptViewState.Failed) {
            transcribe()
        }
    }

    /**
     * Transcribes in the chosen language, once the previous transcription has stopped, so the engine
     * runs one at a time. A transcription stopped while it waits still waits, so the next one waits for
     * its predecessor too. A transcription that was stopped no longer changes the transcript. Once the
     * language has been downloaded, it counts as on the device.
     */
    private fun transcribe() {
        val language = languages.value?.chosen(languageTag.value) ?: return
        val previous = transcription
        previous?.cancel()
        transcript.value = if (language.isOnDevice) {
            TranscriptViewState.Transcribing(text = "")
        } else {
            TranscriptViewState.Downloading(progress = null)
        }
        transcription = viewModelScope.launch {
            withContext(NonCancellable) { previous?.join() }
            ensureActive()
            coRunCatchingException {
                transcribeAudioRecording(userId, file, language).collect { progress ->
                    currentCoroutineContext().ensureActive()
                    if (progress !is TranscriptionProgress.Downloading && !language.isOnDevice) {
                        languages.value = languages.value?.onDevice(language)
                    }
                    transcript.value = progress.toViewState()
                }
            }.onFailure { error ->
                currentCoroutineContext().ensureActive()
                CoreLogger.w(LogTag.AUDIO_RECORDING, "Transcription failed: ${error.javaClass.simpleName}")
                transcript.value = TranscriptViewState.Failed(
                    if (error is TranscriptionException.NoConnection) {
                        TranscriptViewState.Failed.Reason.NO_CONNECTION
                    } else {
                        TranscriptViewState.Failed.Reason.OTHER
                    }
                )
            }
        }
    }

    private fun TranscriptionLanguages.onDevice(language: TranscriptionLanguage): TranscriptionLanguages {
        fun TranscriptionLanguage.update() = if (locale == language.locale) copy(isOnDevice = true) else this
        return copy(languages = languages.map { item -> item.update() }, preselected = preselected?.update())
    }

    /** Stops a running transcription; a finished transcript is kept for a new selection. */
    private fun stopTranscription() {
        transcription?.cancel()
        val current = transcript.value
        if (current !is TranscriptViewState.Editable && current != TranscriptViewState.NoSpeech) {
            transcript.value = TranscriptViewState.Idle
        }
    }

    private fun TranscriptionProgress.toViewState(): TranscriptViewState = when (this) {
        is TranscriptionProgress.Downloading -> TranscriptViewState.Downloading(progress)
        is TranscriptionProgress.Transcribing -> TranscriptViewState.Transcribing(text)
        is TranscriptionProgress.Finished -> if (text.isBlank()) {
            TranscriptViewState.NoSpeech
        } else {
            TranscriptViewState.Editable(text.trim())
        }
    }

    private fun onDone() {
        val outputs = outputs(isAudioSelected.value, currentText)
        if (name.value.isBlank() || outputs == null || isUploadInProgress.value) return
        isUploadInProgress.value = true
        // Saved now, while the screen is in the foreground: the activity saves its state when it stops.
        savedStateHandle[KEY_DONE_REQUESTED] = true
        viewModelScope.launch {
            uploadAudioRecording(
                userId = userId,
                folderId = folderId,
                file = file,
                name = name.value,
                includeAudio = outputs.includeAudio,
                transcript = outputs.transcript
            )
                .onSuccess { effects.trySend(SaveAudioRecordingEffect.Close) }
                .onFailure { error ->
                    if (error is UploadNotStartedException) {
                        CoreLogger.w(
                            LogTag.AUDIO_RECORDING,
                            "Recording upload not started: ${error.cause.javaClass.simpleName}"
                        )
                        broadcast(
                            error.cause.getDefaultMessage(
                                context = appContext,
                                useExceptionMessage = configurationProvider.useExceptionMessage
                            )
                        )
                        effects.trySend(SaveAudioRecordingEffect.Close)
                        return@onFailure
                    }
                    CoreLogger.w(
                        LogTag.AUDIO_RECORDING,
                        "Recording not handed to the upload: ${error.javaClass.simpleName}"
                    )
                    savedStateHandle[KEY_DONE_REQUESTED] = false
                    isUploadInProgress.value = false
                    when {
                        error is InvalidLinkName.ExceedsMaxLength -> broadcast(
                            appContext.getString(I18N.string.common_error_name_too_long, error.maxLength)
                        )
                        isRecordingGone() -> {
                            broadcast(appContext.getString(I18N.string.audio_recording_failed))
                            effects.trySend(SaveAudioRecordingEffect.Close)
                        }
                        else -> broadcast(
                            error.getDefaultMessage(
                                context = appContext,
                                useExceptionMessage = configurationProvider.useExceptionMessage
                            )
                        )
                    }
                }
        }
    }

    private fun onClose() {
        if (!isUploadInProgress.value) {
            showDiscardConfirmation.value = true
        }
    }

    private fun onConfirmDiscard() {
        if (!showDiscardConfirmation.value) return
        showDiscardConfirmation.value = false
        applicationScope.launch(Dispatchers.Main.immediate) { discardAudioRecording(userId, file) }
        effects.trySend(SaveAudioRecordingEffect.Close)
    }

    private fun broadcast(message: String) {
        broadcastMessages(
            userId = userId,
            message = message,
            type = BroadcastMessage.Type.ERROR
        )
    }

    companion object {
        const val KEY_SHARE_ID = "shareId"
        const val KEY_FOLDER_ID = "folderId"
        const val KEY_FILE = "file"
        const val KEY_BASENAME = "basename"
        private const val KEY_NAME = "recordingName"
        private const val KEY_AUDIO_SELECTED = "audioSelected"
        private const val KEY_DONE_REQUESTED = "doneRequested"
        private const val KEY_TEXT_SELECTED = "textSelected"
        private const val KEY_LANGUAGE = "transcriptionLanguage"
    }

    private data class TextState(
        val languages: TranscriptionLanguages?,
        val isSelected: Boolean,
        val languageTag: String?,
        val transcript: TranscriptViewState
    )

    private data class Dialogs(val showDiscardConfirmation: Boolean, val showLanguagePicker: Boolean)

    private data class Outputs(val includeAudio: Boolean, val transcript: String?)
}
