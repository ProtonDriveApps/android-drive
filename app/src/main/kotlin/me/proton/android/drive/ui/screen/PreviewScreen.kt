/*
 * Copyright (c) 2023 Proton AG.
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
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import me.proton.android.drive.ui.MainActivity
import me.proton.android.drive.ui.component.OpenWithLauncher
import me.proton.android.drive.ui.effect.PreviewEffect
import me.proton.android.drive.ui.viewmodel.PreviewViewModel
import me.proton.core.compose.activity.KeepScreenOn
import me.proton.core.drive.base.presentation.component.Deferred
import me.proton.core.drive.base.presentation.component.ModalBottomSheet
import me.proton.core.drive.base.presentation.component.ModalBottomSheetViewState
import me.proton.core.drive.base.presentation.component.rememberModalBottomSheetContentState
import me.proton.core.drive.files.preview.presentation.component.Preview
import me.proton.core.drive.files.preview.presentation.component.PreviewEmpty
import me.proton.core.drive.files.preview.presentation.component.state.PreviewContentState
import me.proton.core.drive.link.domain.entity.AlbumId
import me.proton.core.drive.link.domain.entity.LinkId
import kotlin.time.Duration.Companion.seconds

@Composable
fun PreviewScreen(
    navigateBack: () -> Unit,
    navigateToFileOrFolderOptions: (LinkId, AlbumId?) -> Unit,
    navigateToProtonDocsInsertImageOptions: () -> Unit,
) = PreviewScreen(
    viewModel = hiltViewModel(),
    navigateBack = navigateBack,
    navigateToFileOrFolderOptions = navigateToFileOrFolderOptions,
    navigateToProtonDocsInsertImageOptions = navigateToProtonDocsInsertImageOptions,
    modifier = Modifier.fillMaxSize(),
)

@Composable
fun PreviewScreen(
    viewModel: PreviewViewModel,
    navigateBack: () -> Unit,
    navigateToFileOrFolderOptions: (LinkId, AlbumId?) -> Unit,
    navigateToProtonDocsInsertImageOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KeepScreenOn()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val modalBottomSheetContentState = rememberModalBottomSheetContentState()
    val mainActivity = LocalActivity.current as? MainActivity
    LaunchedEffect(LocalContext.current) {
        viewModel.previewEffect
            .onEach { previewEffect ->
                when (previewEffect) {
                    is PreviewEffect.Fullscreen -> {
                        mainActivity?.run {
                            if (previewEffect.isFullscreen) {
                                hideSystemBars()
                            } else {
                                showSystemBars()
                            }
                        }
                    }
                    PreviewEffect.Close -> navigateBack()
                }
            }
            .launchIn(this)
    }
    val isFullScreen by viewState.isFullscreen.collectAsStateWithLifecycle(
        initialValue = false
    )
    BackHandler(enabled = isFullScreen) {
        viewModel.toggleFullscreen()
    }
    // Launches only while the screen is started: a download that finished in the background
    // opens the chooser when the user returns.
    OpenWithLauncher(
        state = viewModel.openWithState,
        locked = viewModel.openWithLocked,
        isLocked = viewModel::isOpenWithLocked,
        onLaunchResult = viewModel::onOpenWithLaunchResult,
    )
    ModalBottomSheet(
        sheetState = modalBottomSheetContentState.sheetState,
        sheetContent = modalBottomSheetContentState.sheetContent.value,
        viewState = remember { ModalBottomSheetViewState() },
    ) {
        when(viewState.previewContentState) {
            PreviewContentState.Content -> {
                Preview(
                    viewState = viewState,
                    viewEvent = viewModel.viewEvent(
                        navigateBack = navigateBack,
                        navigateToFileOrFolderOptions = navigateToFileOrFolderOptions,
                        navigateToProtonDocsInsertImageOptions = navigateToProtonDocsInsertImageOptions,
                    ),
                    modifier = modifier,
                ) { page ->
                    viewModel.onPageChanged(page)
                }
            }
            PreviewContentState.Loading -> {
                Box(modifier.fillMaxSize()) {
                    Deferred(duration = 1.seconds) {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                }
            }
            PreviewContentState.Empty -> {
                Deferred(duration = 1.seconds) {
                    PreviewEmpty(
                        navigateBack = navigateBack,
                    )
                }
            }
        }
    }
}
