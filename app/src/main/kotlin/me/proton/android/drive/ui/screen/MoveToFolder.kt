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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import me.proton.android.drive.ui.component.FolderCreatedEffect
import me.proton.android.drive.ui.component.rememberFolderHighlightState
import me.proton.android.drive.ui.effect.SnackbarEffect
import me.proton.android.drive.ui.viewmodel.MoveToFolderViewModel
import me.proton.core.compose.theme.ProtonDimens.DefaultSpacing
import me.proton.core.compose.theme.ProtonDimens.SmallSpacing
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultHighlightNorm
import me.proton.core.compose.theme.headlineSmallNorm
import me.proton.core.drive.base.presentation.component.EncryptedItem
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHost
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.base.presentation.component.ProtonSnackbarType
import me.proton.core.drive.base.presentation.component.TopAppBar
import me.proton.core.drive.base.presentation.component.TopBarActions
import me.proton.core.drive.files.presentation.component.DriveLinksFlow
import me.proton.core.drive.files.presentation.component.Files
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.i18n.R as I18N

@ExperimentalCoroutinesApi
@Composable
fun MoveToFolder(
    modifier: Modifier = Modifier,
    navigateToCreateFolder: (parentId: FolderId) -> Unit,
    navigateBack: () -> Unit,
) {
    val viewModel = hiltViewModel<MoveToFolderViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val viewEvent = remember(viewModel, navigateBack) { viewModel.viewEvent(navigateToCreateFolder, navigateBack) }
    val snackbarHostState = remember { ProtonSnackbarHostState() }
    val folderHighlightState = rememberFolderHighlightState()
    FolderCreatedEffect(
        flow = viewModel.folderCreatedFlow,
        onConsumed = viewModel::consumeFolderCreated,
        action = { folderId -> folderHighlightState.scrollToId = folderId },
    )

    val resources = LocalResources.current
    LaunchedEffect(viewModel, LocalContext.current) {
        viewModel.snackbarEffect
            .onEach { effect ->
                when (effect) {
                    is SnackbarEffect.ShowSnackbar -> snackbarHostState.showSnackbar(
                        type = ProtonSnackbarType.ERROR,
                        message = when (effect) {
                            is SnackbarEffect.ShowSnackbar.Message -> effect.message
                            is SnackbarEffect.ShowSnackbar.Resource -> resources.getString(effect.resource)
                        }
                    )
                }
            }
            .launchIn(this)
    }

    BackHandler { viewEvent.onTopAppBarNavigation() }

    Box(
        modifier
            .systemBarsPadding()
            .testTag(MoveToFolderScreenTestTag.screen)
    ) {
        Column {
            TopAppBar(
                navigationIcon = painterResource(id = viewState.navigationIconResId),
                navigationContentDescription = viewState.navigationContentDescription,
                onNavigationIcon = viewEvent.onTopAppBarNavigation,
                title = { modifier ->
                    Title(
                        title = viewState.title,
                        isTitleEncrypted = viewState.isTitleEncrypted,
                        modifier = modifier,
                    )
                }
            ) {
                TopBarActions(actionFlow = viewState.topBarActions)
            }
            SingleRowLinkNames(
                linkNames = viewState.driveLinks,
                modifier = Modifier
                    .padding(horizontal = DefaultSpacing, vertical = SmallSpacing),
            )
            Files(
                modifier = Modifier.weight(1f),
                driveLinks = DriveLinksFlow.PagingList(
                    value = viewModel.driveLinks,
                    effect = viewModel.listEffect
                ),
                viewState = viewState.filesViewState,
                viewEvent = viewEvent,
                showTopAppBar = false,
                scrollToId = folderHighlightState.scrollToId,
                onScrollCompleted = folderHighlightState::onScrollCompleted,
                highlightedId = folderHighlightState.highlightedId,
            ) {}

            Row(
                Modifier
                    .align(Alignment.End)
                    .padding(SmallSpacing)
            ) {
                OutlinedButton(
                    onClick = navigateBack,
                ) {
                    Text(text = stringResource(id = I18N.string.move_file_dismiss_action))
                }

                Button(
                    modifier = Modifier
                        .padding(start = SmallSpacing)
                        .testTag(MoveToFolderScreenTestTag.moveButton),
                    enabled = viewState.isMoveButtonEnabled,
                    onClick = viewEvent.move,
                ) {
                    Text(stringResource(id = I18N.string.move_file_confirm_action))
                }
            }

        }
        ProtonSnackbarHost(
            modifier = Modifier.align(Alignment.BottomCenter),
            hostState = snackbarHostState,
        )
    }
}

@Composable
fun Title(
    title: String,
    isTitleEncrypted: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${stringResource(id = I18N.string.move_to)} ",
            style = ProtonTheme.typography.headlineSmallNorm,
        )
        if (isTitleEncrypted) {
            EncryptedItem(
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                style = ProtonTheme.typography.defaultHighlightNorm,
            )
        }
    }
}

object MoveToFolderScreenTestTag {
    const val screen = "move to folder screen"
    const val moveButton = "move button"
}
