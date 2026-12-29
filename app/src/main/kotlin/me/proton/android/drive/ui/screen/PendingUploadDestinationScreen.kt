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

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.proton.android.drive.ui.component.FolderCreatedEffect
import me.proton.android.drive.ui.component.rememberFolderHighlightState
import me.proton.android.drive.ui.viewmodel.PendingUploadDestinationViewModel
import me.proton.core.drive.base.presentation.component.HideOverlayWindowsEffect
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.files.presentation.component.DriveLinksFlow
import me.proton.core.drive.link.domain.entity.FolderId

@Composable
fun PendingUploadDestinationScreen(
    navigateToCreateFolder: (parentId: FolderId) -> Unit,
    onDestinationPicked: (folderId: FolderId, ids: Set<String>) -> Unit,
    navigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = hiltViewModel<PendingUploadDestinationViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val viewEvent = remember(viewModel) {
        viewModel.viewEvent(navigateToCreateFolder, onDestinationPicked, navigateBack)
    }
    val snackbarHostState = remember { ProtonSnackbarHostState() }
    val folderHighlightState = rememberFolderHighlightState()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        HideOverlayWindowsEffect()
    }
    FolderCreatedEffect(
        flow = viewModel.folderCreatedFlow,
        onConsumed = viewModel::consumeFolderCreated,
        action = { folderId -> folderHighlightState.scrollToId = folderId }
    )
    UploadToSnackbarEffect(effects = viewModel.snackbarEffect, snackbarHostState = snackbarHostState)
    UploadTo(
        viewState = viewState,
        viewEvent = viewEvent,
        driveLinks = DriveLinksFlow.PagingList(
            value = viewModel.driveLinks,
            effect = viewModel.listEffect
        ),
        snackbarHostState = snackbarHostState,
        scrollToId = folderHighlightState.scrollToId,
        onScrollCompleted = folderHighlightState::onScrollCompleted,
        highlightedId = folderHighlightState.highlightedId,
        exitApp = navigateBack,
        modifier = modifier
    )
}
