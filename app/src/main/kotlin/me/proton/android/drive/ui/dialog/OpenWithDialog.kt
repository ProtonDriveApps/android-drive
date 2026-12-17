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
package me.proton.android.drive.ui.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.emptyFlow
import me.proton.android.drive.ui.component.OpenWithLauncher
import me.proton.android.drive.ui.viewmodel.OpenWithViewModel
import me.proton.android.drive.ui.viewmodel.ShareState
import me.proton.android.drive.ui.viewstate.OpenWithViewState
import me.proton.core.compose.theme.ProtonTheme

/**
 * Dialog route for Open with from the file options sheet: shows a progress dialog only while a
 * newer version downloads, and closes itself once the run ended. Cancel closes it, which stops the
 * run.
 */
@Composable
fun OpenWithDialog(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val viewModel = hiltViewModel<OpenWithViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle()
    val viewEvent = remember(viewModel, onDismiss) { viewModel.viewEvent(onCancel = onDismiss) }
    LaunchedEffect(viewState.isDone) {
        if (viewState.isDone) onDismiss()
    }
    OpenWithLauncher(
        state = viewModel.launchState,
        locked = viewModel.locked,
        isLocked = viewModel::isLocked,
        onLaunchResult = viewEvent.onLaunchResult,
    )
    OpenWithDialogContent(
        state = viewState.openWith,
        title = viewState.title,
        onCancel = viewEvent.onCancel,
        modifier = modifier,
    )
}

@Composable
internal fun OpenWithDialogContent(
    state: OpenWithViewState,
    title: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        is OpenWithViewState.Downloading -> ProgressDialog(
            state = ShareState.Downloading(state.progress ?: emptyFlow()),
            title = title,
            modifier = modifier,
            onDismiss = onCancel,
        )
        OpenWithViewState.Idle,
        OpenWithViewState.Preparing,
        is OpenWithViewState.Launch,
        is OpenWithViewState.Failed -> Unit
    }
}

@Preview
@Composable
private fun OpenWithDialogDownloadingPreview() {
    ProtonTheme {
        OpenWithDialogContent(
            state = OpenWithViewState.Downloading(null),
            title = "document.pdf",
            onCancel = {},
        )
    }
}
