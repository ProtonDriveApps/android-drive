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

package me.proton.android.drive.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.proton.android.drive.ui.viewmodel.SaveAudioRecordingViewModel
import me.proton.core.compose.activity.KeepScreenOn
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.drive.audio.recording.presentation.component.SaveAudioRecording
import me.proton.core.drive.audio.recording.presentation.effect.SaveAudioRecordingEffect
import me.proton.core.drive.audio.recording.presentation.viewevent.SaveAudioRecordingViewEvent
import me.proton.core.drive.audio.recording.presentation.viewstate.SaveAudioRecordingViewState
import me.proton.core.drive.base.presentation.effect.CollectEffects

@Composable
fun SaveAudioRecordingScreen(navigateBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<SaveAudioRecordingViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(viewModel.initialViewState)
    CollectEffects(viewModel.effect) { effect ->
        when (effect) {
            SaveAudioRecordingEffect.Close -> navigateBack()
        }
    }
    SaveAudioRecordingScreen(
        viewState = viewState,
        viewEvent = viewModel.viewEvent,
        modifier = modifier
    )
}

@Composable
fun SaveAudioRecordingScreen(
    viewState: SaveAudioRecordingViewState,
    viewEvent: SaveAudioRecordingViewEvent,
    modifier: Modifier = Modifier
) {
    if (viewState.isUploadInProgress) {
        KeepScreenOn()
    }
    BackHandler { viewEvent.onClose() }
    SaveAudioRecording(
        viewState = viewState,
        viewEvent = viewEvent,
        modifier = modifier
            .fillMaxSize()
            .background(ProtonTheme.colors.backgroundNorm)
    )
}
