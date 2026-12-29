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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.proton.android.drive.ui.effect.PendingUploadsEffect
import me.proton.android.drive.ui.viewmodel.PendingUploadsViewModel
import me.proton.core.drive.base.domain.provider.MimeTypeProvider
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHost
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.base.presentation.component.ProtonSnackbarType
import me.proton.core.drive.base.presentation.component.rememberCreateDocumentLauncher
import me.proton.core.drive.base.presentation.component.rememberFolderPickerLauncher
import me.proton.core.drive.base.presentation.extension.launchWithNotFound
import me.proton.core.drive.pending.upload.presentation.component.PendingUploads
import me.proton.core.drive.i18n.R as I18N

@Composable
fun PendingUploadsScreen(
    navigateBack: () -> Unit,
    navigateToDestinationPicker: (ids: Set<String>) -> Unit,
    navigateToStorageFull: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = hiltViewModel<PendingUploadsViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val viewEvent = remember(viewModel) { viewModel.viewEvent(navigateBack = navigateBack) }
    val snackbarHostState = remember { ProtonSnackbarHostState() }
    val exportMimeType = remember { mutableStateOf(MimeTypeProvider.DEFAULT_MIME_TYPE) }
    val createDocumentLauncher = rememberCreateDocumentLauncher(
        mimeType = MimeTypeProvider.DEFAULT_MIME_TYPE,
        onDocumentCreated = viewModel::onExportDocument,
        modifyIntent = { intent -> intent.type = exportMimeType.value }
    )
    val folderPickerLauncher = rememberFolderPickerLauncher(onFolderPicked = viewModel::onExportFolder)
    PendingUploadsEffectHandler(
        effects = viewModel.effect,
        snackbarHostState = snackbarHostState,
        navigateToDestinationPicker = navigateToDestinationPicker,
        onDestinationPickerOpened = viewModel::onDestinationPickerOpened,
        navigateToStorageFull = navigateToStorageFull,
        exportFile = { effect ->
            exportMimeType.value = effect.mimeType
            createDocumentLauncher.launchWithNotFound(effect.name) {
                viewModel.onExportPickerNotFound(I18N.string.operation_create_document)
            }
        },
        exportFiles = {
            folderPickerLauncher.launchWithNotFound {
                viewModel.onExportPickerNotFound(I18N.string.operation_open_document)
            }
        },
        onShown = viewModel::onShown
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        PendingUploads(
            viewState = viewState,
            viewEvent = viewEvent,
            modifier = Modifier.fillMaxSize()
        )
        ProtonSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
internal fun PendingUploadsEffectHandler(
    effects: Flow<PendingUploadsEffect>,
    snackbarHostState: ProtonSnackbarHostState,
    navigateToDestinationPicker: (ids: Set<String>) -> Unit,
    onDestinationPickerOpened: () -> Unit,
    navigateToStorageFull: () -> Unit,
    exportFile: (PendingUploadsEffect.ExportFile) -> Unit,
    exportFiles: () -> Unit,
    onShown: () -> Unit
) {
    val currentNavigateToDestinationPicker by rememberUpdatedState(navigateToDestinationPicker)
    val currentOnDestinationPickerOpened by rememberUpdatedState(onDestinationPickerOpened)
    val currentNavigateToStorageFull by rememberUpdatedState(navigateToStorageFull)
    val currentExportFile by rememberUpdatedState(exportFile)
    val currentExportFiles by rememberUpdatedState(exportFiles)
    val currentOnShown by rememberUpdatedState(onShown)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(effects, lifecycleOwner) {
        launch {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.Main.immediate) {
                    effects.collect { effect ->
                        when (effect) {
                            is PendingUploadsEffect.ShowError -> this@LaunchedEffect.launch {
                                snackbarHostState.showSnackbar(
                                    type = ProtonSnackbarType.ERROR,
                                    message = effect.message
                                )
                            }
                            is PendingUploadsEffect.NavigateToDestinationPicker -> {
                                currentNavigateToDestinationPicker(effect.ids)
                                currentOnDestinationPickerOpened()
                            }
                            PendingUploadsEffect.NavigateToStorageFull -> currentNavigateToStorageFull()
                            is PendingUploadsEffect.ExportFile -> currentExportFile(effect)
                            PendingUploadsEffect.ExportFiles -> currentExportFiles()
                        }
                    }
                }
            }
        }
        currentOnShown()
    }
}
