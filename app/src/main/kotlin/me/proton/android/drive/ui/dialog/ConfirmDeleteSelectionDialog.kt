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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import me.proton.android.drive.ui.effect.ConfirmDeleteSelectionEffect
import me.proton.android.drive.ui.viewmodel.ConfirmDeleteSelectionDialogViewModel
import me.proton.core.drive.files.presentation.component.confirmation.ConfirmDeleteSelectionDialogContent

@Composable
@ExperimentalCoroutinesApi
fun ConfirmDeleteSelectionDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConfirmDeleteSelectionDialogViewModel = hiltViewModel(),
) {
    val viewEvent = remember(viewModel, onDismiss) { viewModel.viewEvent(onDismiss) }
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Main.immediate) {
                viewModel.effect.collect { effect ->
                    when (effect) {
                        ConfirmDeleteSelectionEffect.Dismiss -> currentOnDismiss()
                    }
                }
            }
        }
    }
    val count = viewState.count ?: return

    ConfirmDeleteSelectionDialogContent(
        modifier = modifier,
        count = count,
        onDismiss = onDismiss,
        onConfirm = viewEvent.onConfirm,
    )
}
