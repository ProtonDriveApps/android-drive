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

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.compose.theme.defaultSmallWeak
import me.proton.core.compose.theme.defaultWeak
import me.proton.core.compose.theme.headlineSmallNorm
import me.proton.core.drive.audio.recording.presentation.extension.languageName
import me.proton.core.drive.audio.recording.presentation.viewevent.SaveAudioRecordingViewEvent
import me.proton.core.drive.audio.recording.presentation.viewstate.TextOptionViewState
import me.proton.core.drive.audio.recording.presentation.viewstate.TranscriptViewState
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.presentation.component.ProtonTextButton
import me.proton.core.drive.base.presentation.component.protonOutlineTextFieldColors
import java.util.Locale
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

/**
 * The Text output of the Save screen: the option, and while it is selected, the language and the
 * transcript. Nothing is shown when the device cannot transcribe.
 */
@Composable
internal fun TextOutput(
    text: TextOptionViewState,
    viewEvent: SaveAudioRecordingViewEvent,
    modifier: Modifier = Modifier
) {
    val title = stringResource(I18N.string.audio_recording_save_text_title)
    val description = stringResource(I18N.string.audio_recording_save_text_description)
    when (text) {
        TextOptionViewState.Hidden -> Unit
        TextOptionViewState.Loading -> OutputCheckbox(
            checked = false,
            title = title,
            description = description,
            onToggle = {},
            modifier = modifier.testTag(AudioRecordingTestTag.textOption),
            loadingDescription = stringResource(I18N.string.audio_recording_save_text_loading)
        )
        is TextOptionViewState.Shown -> Column(modifier = modifier) {
            OutputCheckbox(
                checked = text.isSelected,
                title = title,
                description = description,
                onToggle = viewEvent.onTextToggled,
                modifier = Modifier.testTag(AudioRecordingTestTag.textOption)
            )
            if (text.isSelected) {
                LanguageRow(language = text.language, onClick = viewEvent.onLanguageClicked)
                Transcript(
                    transcript = text.transcript,
                    language = text.language,
                    onTranscriptChanged = viewEvent.onTranscriptChanged,
                    onRetry = viewEvent.onRetryTranscription,
                    modifier = Modifier.padding(horizontal = ProtonDimens.DefaultSpacing)
                )
            }
        }
    }
}

@Composable
private fun LanguageRow(
    language: Locale,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayLocale = LocalConfiguration.current.locales[0]
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .fillMaxWidth()
            .padding(horizontal = ProtonDimens.DefaultSpacing, vertical = ProtonDimens.MediumSpacing)
            .testTag(AudioRecordingTestTag.languageRow),
        horizontalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(I18N.string.audio_recording_language_title),
            style = ProtonTheme.typography.defaultWeak
        )
        Text(
            text = language.languageName(displayLocale),
            style = ProtonTheme.typography.defaultNorm,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1F)
        )
        Icon(
            painter = painterResource(CorePresentation.drawable.ic_proton_chevron_down),
            contentDescription = null,
            tint = ProtonTheme.colors.iconWeak,
            modifier = Modifier.size(ProtonDimens.SmallIconSize)
        )
    }
}

@Composable
private fun Transcript(
    transcript: TranscriptViewState,
    language: Locale,
    onTranscriptChanged: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing)
    ) {
        when (transcript) {
            TranscriptViewState.Idle -> Unit
            is TranscriptViewState.Downloading -> TranscriptProgress(
                text = transcript.progress?.let { progress ->
                    stringResource(
                        I18N.string.audio_recording_transcript_downloading_progress,
                        (progress.value * PERCENT).toInt()
                    )
                } ?: stringResource(I18N.string.audio_recording_transcript_downloading),
                progress = transcript.progress
            )
            is TranscriptViewState.Transcribing -> {
                TranscriptProgress(text = stringResource(I18N.string.audio_recording_transcribing), progress = null)
                if (transcript.text.isNotEmpty()) {
                    ReadOnlyTranscript(text = transcript.text)
                }
            }
            is TranscriptViewState.Editable -> EditableTranscript(
                text = transcript.text,
                language = language,
                onTranscriptChanged = onTranscriptChanged
            )
            TranscriptViewState.NoSpeech -> {
                Text(
                    text = stringResource(I18N.string.audio_recording_no_speech),
                    style = ProtonTheme.typography.defaultSmallWeak
                )
                ReadOnlyTranscript(text = "")
            }
            is TranscriptViewState.Failed -> TranscriptFailure(reason = transcript.reason, onRetry = onRetry)
        }
    }
}

@Composable
private fun TranscriptProgress(
    text: String,
    progress: Percentage?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing)
    ) {
        Text(text = text, style = ProtonTheme.typography.defaultSmallWeak)
        if (progress == null) {
            LinearProgressIndicator(
                color = ProtonTheme.colors.brandNorm,
                trackColor = ProtonTheme.colors.backgroundSecondary,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LinearProgressIndicator(
                progress = { progress.value },
                color = ProtonTheme.colors.brandNorm,
                trackColor = ProtonTheme.colors.backgroundSecondary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ReadOnlyTranscript(text: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = text,
        onValueChange = {},
        readOnly = true,
        label = { Text(text = stringResource(I18N.string.audio_recording_transcript_label)) },
        textStyle = ProtonTheme.typography.body1Regular,
        colors = TextFieldDefaults.protonOutlineTextFieldColors(),
        modifier = modifier
            .fillMaxWidth()
            .transcriptSemantics()
    )
}

/**
 * The finished transcript. The selection is visual state; the text lives in the view state. A new
 * transcript replaces the old one only after a language change, which is the key, so the field starts
 * again from the new text.
 */
@Composable
private fun EditableTranscript(
    text: String,
    language: Locale,
    onTranscriptChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var textFieldValue by remember(language) { mutableStateOf(TextFieldValue(text)) }
    NoPersonalizedLearning {
        OutlinedTextField(
            value = textFieldValue,
            onValueChange = { input ->
                if (input.text != textFieldValue.text) {
                    onTranscriptChanged(input.text)
                }
                textFieldValue = input
            },
            label = { Text(text = stringResource(I18N.string.audio_recording_transcript_label)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = ProtonTheme.typography.body1Regular,
            colors = TextFieldDefaults.protonOutlineTextFieldColors(),
            modifier = modifier
                .fillMaxWidth()
                .transcriptSemantics()
        )
    }
}

/**
 * Marks the transcript as sensitive data. Compose already reports text fields to autofill services as
 * sensitive, and this keeps it so; from API 34 it also hides the transcript from accessibility
 * services that are not accessibility tools. Tools such as TalkBack still read it.
 */
private fun Modifier.transcriptSemantics() = this
    .semantics { isSensitiveData = true }
    .testTag(AudioRecordingTestTag.transcriptTextField)

@Composable
private fun TranscriptFailure(
    reason: TranscriptViewState.Failed.Reason,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(
                when (reason) {
                    TranscriptViewState.Failed.Reason.NO_CONNECTION ->
                        I18N.string.audio_recording_transcription_no_connection
                    TranscriptViewState.Failed.Reason.OTHER -> I18N.string.audio_recording_transcription_failed
                }
            ),
            style = ProtonTheme.typography.defaultSmallWeak,
            color = ProtonTheme.colors.notificationError,
            modifier = Modifier.weight(1F)
        )
        ProtonTextButton(onClick = onRetry) {
            Text(
                text = stringResource(I18N.string.common_retry_action),
                style = ProtonTheme.typography.headlineSmallNorm,
                color = ProtonTheme.colors.interactionNorm
            )
        }
    }
}

/**
 * Asks the keyboard not to learn from what is typed in [content], as an incognito field does: the
 * transcript is what the user said in the recording.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NoPersonalizedLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(interceptor = NoPersonalizedLearningInterceptor, content = content)
}

/** One instance: a new interceptor while the keyboard is open would restart its session. */
@OptIn(ExperimentalComposeUiApi::class)
private val NoPersonalizedLearningInterceptor = PlatformTextInputInterceptor { request, nextHandler ->
    nextHandler.startInputMethod(
        PlatformTextInputMethodRequest { outAttributes ->
            request.createInputConnection(outAttributes).also {
                outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
        }
    )
}

private const val PERCENT = 100
