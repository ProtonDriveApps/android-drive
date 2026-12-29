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

package me.proton.core.drive.audio.recording.presentation.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.captionWeak
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.compose.theme.headlineSmallNorm
import me.proton.core.compose.theme.interactionNorm
import me.proton.core.drive.audio.recording.presentation.viewevent.SaveAudioRecordingViewEvent
import me.proton.core.drive.audio.recording.presentation.viewstate.SaveAudioRecordingViewState
import me.proton.core.drive.audio.recording.presentation.viewstate.TextOptionViewState
import me.proton.core.drive.audio.recording.presentation.viewstate.TranscriptViewState
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.presentation.component.ProtonTextButton
import me.proton.core.drive.base.presentation.component.TopAppBar
import me.proton.core.drive.base.presentation.component.protonTextFieldColors
import me.proton.core.drive.base.presentation.theme.DriveTheme
import java.util.Locale
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@Composable
fun SaveAudioRecording(
    viewState: SaveAudioRecordingViewState,
    viewEvent: SaveAudioRecordingViewEvent,
    modifier: Modifier = Modifier
) {
    // Hides the keyboard, so an error that keeps the screen is not shown under it.
    val focusManager = LocalFocusManager.current
    val onDone = {
        focusManager.clearFocus()
        viewEvent.onDone()
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(AudioRecordingTestTag.saveScreen)
    ) {
        TopAppBar(
            navigationIcon = painterResource(CorePresentation.drawable.ic_proton_cross),
            navigationContentDescription = stringResource(I18N.string.common_close_action),
            onNavigationIcon = viewEvent.onClose,
            title = stringResource(I18N.string.audio_recording_save_title),
            modifier = Modifier.statusBarsPadding(),
            actions = {
                ProtonTextButton(
                    onClick = onDone,
                    enabled = viewState.isDoneEnabled,
                    loading = viewState.isUploadInProgress
                ) {
                    Text(
                        text = stringResource(I18N.string.common_done_action),
                        style = ProtonTheme.typography.headlineSmallNorm,
                        color = ProtonTheme.colors.interactionNorm(viewState.isDoneEnabled)
                    )
                }
            }
        )
        // The transcript can be long and is edited above the keyboard.
        Column(
            modifier = Modifier
                .weight(1F)
                .imePadding()
                .verticalScroll(rememberScrollState())
        ) {
            RecordingName(
                name = viewState.name,
                onNameChanged = viewEvent.onNameChanged,
                onDone = onDone,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(I18N.string.common_save_as_action),
                color = ProtonTheme.colors.brandNorm,
                style = ProtonTheme.typography.body1Medium,
                modifier = Modifier.padding(start = ProtonDimens.DefaultSpacing, top = ProtonDimens.DefaultSpacing)
            )
            OutputCheckbox(
                checked = viewState.isAudioSelected,
                title = stringResource(I18N.string.audio_recording_save_audio_title),
                description = stringResource(I18N.string.audio_recording_save_audio_description),
                onToggle = viewEvent.onAudioToggled
            )
            TextOutput(
                text = viewState.text,
                viewEvent = viewEvent,
                modifier = Modifier.padding(bottom = ProtonDimens.DefaultSpacing)
            )
        }
    }
    if (viewState.showDiscardConfirmation) {
        DiscardRecordingDialog(
            onConfirm = viewEvent.onConfirmDiscard,
            onDismiss = viewEvent.onDismissDiscard
        )
    }
    val text = viewState.text
    if (viewState.showLanguagePicker && text is TextOptionViewState.Shown) {
        TranscriptionLanguageDialog(
            language = text.language,
            languages = text.languages,
            onLanguageSelected = viewEvent.onLanguageSelected,
            onDismiss = viewEvent.onDismissLanguagePicker
        )
    }
}

@Composable
private fun RecordingName(
    name: String,
    onNameChanged: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    // As the document scanner's name field. The selection is visual state; the name lives in the view state.
    val textFieldValue = remember { mutableStateOf(TextFieldValue(name, TextRange(0, name.length))) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    TextField(
        value = textFieldValue.value,
        onValueChange = { input ->
            // A line break (a hardware Enter, or pasted text) cannot be part of a file name: it becomes a space.
            val textField = input.copy(text = input.text.replace(LINE_BREAK, " "))
            if (textField.text != textFieldValue.value.text) {
                onNameChanged(textField.text)
            }
            textFieldValue.value = textField
        },
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Done,
            capitalization = KeyboardCapitalization.Sentences
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        maxLines = NAME_MAX_LINES,
        textStyle = ProtonTheme.typography.body1Regular,
        colors = TextFieldDefaults.protonTextFieldColors(),
        modifier = modifier
            .focusRequester(focusRequester)
            .testTag(AudioRecordingTestTag.nameTextField)
    )
}

/**
 * An output to save. With a [loadingDescription], a progress indicator described by it replaces the
 * checkbox and the output cannot be toggled.
 */
@Composable
internal fun OutputCheckbox(
    checked: Boolean,
    title: String,
    description: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    loadingDescription: String? = null
) {
    Row(
        modifier = modifier
            .clickable(enabled = loadingDescription == null, onClick = onToggle)
            .fillMaxWidth()
            .padding(horizontal = ProtonDimens.ExtraSmallSpacing, vertical = ProtonDimens.SmallSpacing),
        horizontalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(ProtonDimens.DefaultButtonMinHeight),
            contentAlignment = Alignment.Center
        ) {
            if (loadingDescription == null) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = null,
                    modifier = Modifier.size(ProtonDimens.DefaultIconSize)
                )
            } else {
                CircularProgressIndicator(
                    color = ProtonTheme.colors.brandNorm,
                    strokeWidth = LoadingStrokeWidth,
                    modifier = Modifier
                        .size(ProtonDimens.DefaultIconSize)
                        .semantics { contentDescription = loadingDescription }
                )
            }
        }
        Column(modifier = Modifier.weight(1F)) {
            Text(
                text = title,
                style = ProtonTheme.typography.defaultNorm,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Takes as many lines as it needs: a large font on a narrow screen must not cut it off.
            Text(
                text = description,
                style = ProtonTheme.typography.captionWeak
            )
        }
    }
}

private const val NAME_MAX_LINES = 3
private val LoadingStrokeWidth = 2.dp
private val LINE_BREAK = Regex("[\r\n]")

private object PreviewSaveViewEvent : SaveAudioRecordingViewEvent {
    override val onNameChanged = { _: String -> }
    override val onAudioToggled = {}
    override val onTextToggled = {}
    override val onLanguageClicked = {}
    override val onLanguageSelected = { _: Locale -> }
    override val onDismissLanguagePicker = {}
    override val onTranscriptChanged = { _: String -> }
    override val onRetryTranscription = {}
    override val onDone = {}
    override val onClose = {}
    override val onConfirmDiscard = {}
    override val onDismissDiscard = {}
}

@Preview
@Composable
fun SaveAudioRecordingPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            SaveAudioRecording(
                viewState = SaveAudioRecordingViewState(
                    name = "Recording_20261126_140509",
                    isAudioSelected = true,
                    text = previewText(isSelected = false, transcript = TranscriptViewState.Idle),
                    isDoneEnabled = true,
                    isUploadInProgress = false,
                    showDiscardConfirmation = false,
                    showLanguagePicker = false
                ),
                viewEvent = PreviewSaveViewEvent
            )
        }
    }
}

@Preview
@Composable
fun SaveAudioNothingSelectedPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            SaveAudioRecording(
                viewState = SaveAudioRecordingViewState(
                    name = "Recording_20261126_140509",
                    isAudioSelected = false,
                    text = TextOptionViewState.Hidden,
                    isDoneEnabled = false,
                    isUploadInProgress = false,
                    showDiscardConfirmation = false,
                    showLanguagePicker = false
                ),
                viewEvent = PreviewSaveViewEvent
            )
        }
    }
}

@Preview
@Composable
fun SaveAudioUploadingPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            SaveAudioRecording(
                viewState = SaveAudioRecordingViewState(
                    name = "Recording_20261126_140509",
                    isAudioSelected = true,
                    text = previewText(isSelected = false, transcript = TranscriptViewState.Idle),
                    isDoneEnabled = false,
                    isUploadInProgress = true,
                    showDiscardConfirmation = false,
                    showLanguagePicker = false
                ),
                viewEvent = PreviewSaveViewEvent
            )
        }
    }
}

@Preview
@Composable
fun SaveAudioDiscardPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            SaveAudioRecording(
                viewState = SaveAudioRecordingViewState(
                    name = "Recording_20261126_140509",
                    isAudioSelected = true,
                    text = previewText(isSelected = false, transcript = TranscriptViewState.Idle),
                    isDoneEnabled = true,
                    isUploadInProgress = false,
                    showDiscardConfirmation = true,
                    showLanguagePicker = false
                ),
                viewEvent = PreviewSaveViewEvent
            )
        }
    }
}

@Preview
@Composable
fun SaveAudioLanguagesLoadingPreview() {
    SaveAudioPreview(text = TextOptionViewState.Loading, isDoneEnabled = true)
}

@Preview
@Composable
fun SaveAudioDownloadingPreview() {
    SaveAudioPreview(
        text = previewText(
            isSelected = true,
            transcript = TranscriptViewState.Downloading(Percentage(percentage = 40))
        ),
        isDoneEnabled = false
    )
}

@Preview
@Composable
fun SaveAudioDownloadingUnknownPreview() {
    SaveAudioPreview(
        text = previewText(isSelected = true, transcript = TranscriptViewState.Downloading(progress = null)),
        isDoneEnabled = false
    )
}

@Preview
@Composable
fun SaveAudioTranscribingPreview() {
    SaveAudioPreview(
        text = previewText(isSelected = true, transcript = TranscriptViewState.Transcribing(PREVIEW_TRANSCRIPT)),
        isDoneEnabled = false
    )
}

@Preview
@Composable
fun SaveAudioTranscriptPreview() {
    SaveAudioPreview(
        text = previewText(isSelected = true, transcript = TranscriptViewState.Editable(PREVIEW_TRANSCRIPT)),
        isDoneEnabled = true
    )
}

@Preview
@Composable
fun SaveAudioNoSpeechPreview() {
    SaveAudioPreview(
        text = previewText(isSelected = true, transcript = TranscriptViewState.NoSpeech),
        isDoneEnabled = false
    )
}

@Preview
@Composable
fun SaveAudioNoConnectionPreview() {
    SaveAudioPreview(
        text = previewText(
            isSelected = true,
            transcript = TranscriptViewState.Failed(TranscriptViewState.Failed.Reason.NO_CONNECTION)
        ),
        isDoneEnabled = false
    )
}

@Preview
@Composable
fun SaveAudioTranscribeFailedPreview() {
    SaveAudioPreview(
        text = previewText(
            isSelected = true,
            transcript = TranscriptViewState.Failed(TranscriptViewState.Failed.Reason.OTHER)
        ),
        isDoneEnabled = false
    )
}

@Preview
@Composable
fun SaveAudioLanguagePickerPreview() {
    SaveAudioPreview(
        text = previewText(isSelected = true, transcript = TranscriptViewState.Transcribing("")),
        isDoneEnabled = false,
        showLanguagePicker = true
    )
}

@Composable
private fun SaveAudioPreview(
    text: TextOptionViewState,
    isDoneEnabled: Boolean,
    showLanguagePicker: Boolean = false
) {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            SaveAudioRecording(
                viewState = SaveAudioRecordingViewState(
                    name = "Recording_20261126_140509",
                    isAudioSelected = true,
                    text = text,
                    isDoneEnabled = isDoneEnabled,
                    isUploadInProgress = false,
                    showDiscardConfirmation = false,
                    showLanguagePicker = showLanguagePicker
                ),
                viewEvent = PreviewSaveViewEvent
            )
        }
    }
}

private fun previewText(isSelected: Boolean, transcript: TranscriptViewState) = TextOptionViewState.Shown(
    isSelected = isSelected,
    language = Locale.forLanguageTag("en-US"),
    languages = listOf("en-US", "de-DE", "fr-FR", "es-ES").map(Locale::forLanguageTag),
    transcript = transcript
)

private const val PREVIEW_TRANSCRIPT = "Thanks for joining. Today we go through the release plan, " +
    "then the open questions from last week."
