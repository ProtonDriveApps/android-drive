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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.headlineNorm
import me.proton.core.drive.audio.recording.presentation.R
import me.proton.core.drive.audio.recording.presentation.viewevent.RecordAudioViewEvent
import me.proton.core.drive.audio.recording.presentation.viewstate.RecordAudioViewState
import me.proton.core.drive.base.presentation.component.ProtonAlertDialog
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogButton
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogText
import me.proton.core.drive.base.presentation.component.ProtonSolidButton
import me.proton.core.drive.base.presentation.component.TopAppBar
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@Composable
fun RecordAudio(
    viewState: RecordAudioViewState,
    viewEvent: RecordAudioViewEvent,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(AudioRecordingTestTag.recordScreen)
    ) {
        TopAppBar(
            navigationIcon = painterResource(CorePresentation.drawable.ic_proton_cross),
            navigationContentDescription = stringResource(I18N.string.common_close_action),
            onNavigationIcon = viewEvent.onClose,
            title = stringResource(I18N.string.audio_recording_title),
            modifier = Modifier.statusBarsPadding()
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1F)
                .padding(ProtonDimens.DefaultSpacing),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            SoundLevel(level = viewState.level)
            Spacer(modifier = Modifier.height(ProtonDimens.LargeSpacing))
            SoundWaveform(
                levels = viewState.levels,
                levelCount = viewState.levelCount,
                // Weighted, so it is measured after the circle and the time and gives way first in a short window.
                modifier = Modifier
                    .weight(1F, fill = false)
                    .padding(bottom = ProtonDimens.LargeSpacing)
            )
            Text(
                text = viewState.elapsed,
                style = ProtonTheme.typography.headlineNorm
            )
        }
        ProtonSolidButton(
            onClick = viewEvent.onStop,
            enabled = viewState.isRecording,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(ProtonDimens.DefaultSpacing)
                .heightIn(min = ProtonDimens.DefaultButtonMinHeight)
        ) {
            Text(text = stringResource(I18N.string.audio_recording_stop_action))
        }
    }
    if (viewState.showDiscardConfirmation) {
        DiscardRecordingDialog(
            onConfirm = viewEvent.onConfirmDiscard,
            onDismiss = viewEvent.onDismissDiscard
        )
    }
}

@Composable
private fun SoundLevel(level: Float, modifier: Modifier = Modifier) {
    val description = stringResource(I18N.string.audio_recording_level_description)
    Box(
        modifier = modifier
            .size(LevelAreaSize)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(level.coerceIn(0F, 1F), 0F..1F)
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(MinLevelSize + (LevelAreaSize - MinLevelSize) * level.coerceIn(0F, 1F))
                .clip(CircleShape)
                .background(ProtonTheme.colors.brandNorm.copy(alpha = LEVEL_ALPHA))
        )
        Icon(
            painter = painterResource(R.drawable.ic_microphone),
            contentDescription = null,
            tint = ProtonTheme.colors.brandNorm,
            modifier = Modifier.size(MicrophoneSize)
        )
    }
}

@Composable
fun DiscardRecordingDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    ProtonAlertDialog(
        onDismissRequest = onDismiss,
        titleResId = I18N.string.audio_recording_discard_title,
        text = { ProtonAlertDialogText(textResId = I18N.string.audio_recording_discard_message) },
        confirmButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.audio_recording_discard_action,
                onClick = onConfirm
            )
        },
        dismissButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.common_cancel_action,
                onClick = onDismiss
            )
        },
        modifier = modifier
    )
}

private val LevelAreaSize = 160.dp
private val MinLevelSize = 72.dp
private val MicrophoneSize = 40.dp
private const val LEVEL_ALPHA = 0.2F

/** A few words, a pause, and the words being spoken now at the right edge. */
private val PreviewLevels = List(40) { index ->
    when (index) {
        in 4..18 -> listOf(0.05F, 0.3F, 0.6F, 0.2F, 0.45F, 0.8F, 0.35F)[index % 7]
        in 26..39 -> listOf(0.1F, 0.5F, 0.25F, 0.7F, 0.15F)[index % 5]
        else -> 0.004F
    }
}

private object PreviewViewEvent : RecordAudioViewEvent {
    override val onStop = {}
    override val onClose = {}
    override val onConfirmDiscard = {}
    override val onDismissDiscard = {}
}

@Preview
@Composable
fun RecordAudioRecordingPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            RecordAudio(
                viewState = RecordAudioViewState(
                    elapsed = "01:42",
                    level = 0.6F,
                    isRecording = true,
                    showDiscardConfirmation = false,
                    levels = PreviewLevels,
                    levelCount = PreviewLevels.size.toLong()
                ),
                viewEvent = PreviewViewEvent
            )
        }
    }
}

@Preview
@Composable
fun RecordAudioDiscardPreview() {
    DriveTheme {
        Surface(color = ProtonTheme.colors.backgroundNorm) {
            RecordAudio(
                viewState = RecordAudioViewState(
                    elapsed = "1:02:07",
                    level = 0.1F,
                    isRecording = true,
                    showDiscardConfirmation = true
                ),
                viewEvent = PreviewViewEvent
            )
        }
    }
}
