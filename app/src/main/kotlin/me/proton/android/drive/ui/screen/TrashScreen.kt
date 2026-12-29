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
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import me.proton.android.drive.ui.effect.TrashEffect
import me.proton.android.drive.ui.viewmodel.TrashViewModel
import me.proton.core.compose.theme.ProtonDimens.ExtraSmallSpacing
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultSmallStrongNorm
import me.proton.core.drive.base.presentation.component.ActionButton
import me.proton.core.drive.base.presentation.component.BottomSheetContent
import me.proton.core.drive.base.presentation.component.BottomSheetEntry
import me.proton.core.drive.base.presentation.component.ModalBottomSheet
import me.proton.core.drive.base.presentation.component.ModalBottomSheetViewState
import me.proton.core.drive.base.presentation.component.ProtonPullToRefresh
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHost
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.base.presentation.component.ProtonSnackbarType
import me.proton.core.drive.base.presentation.component.ProtonTab
import me.proton.core.drive.base.presentation.component.TopAppBarHeight
import me.proton.core.drive.base.presentation.component.TopBarActions
import me.proton.core.drive.base.presentation.component.rememberModalBottomSheetContentState
import me.proton.core.drive.files.presentation.component.DriveLinksFlow
import me.proton.core.drive.files.presentation.component.Files
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.selection.domain.entity.SelectionId
import me.proton.core.drive.sorting.domain.entity.Sorting
import me.proton.core.drive.volume.domain.entity.VolumeId
import me.proton.core.util.kotlin.exhaustive
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@Composable
@ExperimentalCoroutinesApi
fun TrashScreen(
    navigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    navigateToEmptyTrash: (VolumeId) -> Unit,
    navigateToFileOrFolderOptions: (linkId: LinkId, selectionId: SelectionId?) -> Unit,
    navigateToMultipleFileOrFolderOptions: (selectionId: SelectionId) -> Unit,
    navigateToSortingDialog: (Sorting) -> Unit,
) {
    val viewModel = hiltViewModel<TrashViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val selected by viewState.selected.collectAsStateWithLifecycle(initialValue = emptySet())
    val inMultiselect = selected.isNotEmpty()
    val viewEvent = remember {
        viewModel.viewEvent(
            navigateBack = navigateBack,
            navigateToFileOrFolderOptions = navigateToFileOrFolderOptions,
            navigateToMultipleFileOrFolderOptions = navigateToMultipleFileOrFolderOptions,
            navigateToSortingDialog = navigateToSortingDialog,
        )
    }
    DisposableEffect(viewEvent) {
        onDispose { viewModel.releaseViewEvent(viewEvent) }
    }
    BackHandler(enabled = inMultiselect) { viewEvent.onBack() }
    val snackbarHostState = remember { ProtonSnackbarHostState() }
    val modalBottomSheetContentState = rememberModalBottomSheetContentState()
    val trashIconState by viewModel.emptyTrashState.collectAsStateWithLifecycle(
        initialValue = EmptyTrashIconState.HIDDEN
    )
    LaunchedEffect(viewModel, LocalContext.current) {
        viewModel.trashEffect
            .onEach { effect ->
                when (effect) {
                    is TrashEffect.ShowSnackbar -> snackbarHostState.showSnackbar(
                        type = ProtonSnackbarType.ERROR,
                        message = effect.message
                    )
                    is TrashEffect.MoreOptions -> {
                        modalBottomSheetContentState.sheetContent.value = { runAction ->
                            TrashMoreOptions {
                                runAction { navigateToEmptyTrash(effect.volumeId) }
                            }
                        }
                        modalBottomSheetContentState.sheetState.show()
                    }
                }
            }
            .launchIn(this)
    }
    ModalBottomSheet(
        sheetState = modalBottomSheetContentState.sheetState,
        sheetContent = modalBottomSheetContentState.sheetContent.value,
        viewState = remember { ModalBottomSheetViewState() },
    ) {
        Column(
            modifier = modifier.systemBarsPadding()
        ) {
            ProtonPullToRefresh(
                isPullToRefreshEnabled = viewState.isRefreshEnabled,
                isRefreshing = viewState.listContentState.isRefreshing,
                onRefresh = viewModel::refresh,
                topPadding = TopAppBarHeight,
            ) {
                Files(
                    driveLinks = DriveLinksFlow.PagingList(viewModel.driveLinks, viewModel.listEffect),
                    viewState = viewState,
                    viewEvent = viewEvent,
                    tabs = {
                        if (viewState.volumesEntries.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                viewState.volumesEntries.forEach { entry ->
                                    ProtonTab(
                                        titleResId = entry.title,
                                        isSelected = entry.isSelected,
                                        enabled = entry.isEnabled,
                                        onTab = { viewEvent.onTab(entry) }
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = ProtonTheme.colors.separatorNorm,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp),
                            )
                        }
                    }
                ) {
                    if (inMultiselect) {
                        TopBarActions(actionFlow = viewState.topBarActions)
                    } else {
                        Crossfade(trashIconState) { trashIconState ->
                            when (trashIconState) {
                                EmptyTrashIconState.HIDDEN -> Unit
                                EmptyTrashIconState.LOADING -> Unit
                                EmptyTrashIconState.VISIBLE -> ActionButton(
                                    modifier = Modifier.padding(end = ExtraSmallSpacing),
                                    icon = CorePresentation.drawable.ic_proton_three_dots_vertical,
                                    contentDescription = I18N.string.trash_more_options,
                                    onClick = viewModel::onMoreOptionsClicked,
                                )
                            }.exhaustive
                        }
                    }
                }

                ProtonSnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
fun TrashMoreOptions(
    modifier: Modifier = Modifier,
    navigateToEmptyTrash: () -> Unit,
) {
    BottomSheetContent(
        modifier = modifier.navigationBarsPadding(),
        header = {
            Text(
                text = stringResource(I18N.string.trash_more_options),
                color = ProtonTheme.colors.textWeak,
                style = ProtonTheme.typography.defaultSmallStrongNorm,
            )
        },
        content = {
            BottomSheetEntry(
                icon = CorePresentation.drawable.ic_proton_trash_cross,
                title = stringResource(id = I18N.string.title_empty_trash_action),
                onClick = navigateToEmptyTrash,
            )
        },
    )
}

enum class EmptyTrashIconState {
    HIDDEN, VISIBLE, LOADING
}
