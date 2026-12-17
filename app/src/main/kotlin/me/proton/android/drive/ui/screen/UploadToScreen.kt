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

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import me.proton.android.drive.ui.component.FolderCreatedEffect
import me.proton.android.drive.ui.component.rememberFolderHighlightState
import me.proton.android.drive.ui.effect.SnackbarEffect
import me.proton.android.drive.ui.viewevent.UploadToViewEvent
import me.proton.android.drive.ui.viewmodel.UploadToViewModel
import me.proton.android.drive.ui.viewstate.UploadToViewState
import me.proton.core.compose.theme.ProtonDimens.DefaultSpacing
import me.proton.core.compose.theme.ProtonDimens.SmallSpacing
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.captionWeak
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.drive.base.presentation.component.ActionButton
import me.proton.core.drive.base.presentation.component.HideOverlayWindowsEffect
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHost
import me.proton.core.drive.base.presentation.component.ProtonSnackbarHostState
import me.proton.core.drive.base.presentation.component.TopAppBar
import me.proton.core.drive.base.presentation.extension.conditional
import me.proton.core.drive.base.presentation.extension.rejectObscuredTouches
import me.proton.core.drive.files.presentation.component.DriveLinksFlow
import me.proton.core.drive.files.presentation.component.Files
import me.proton.core.drive.link.domain.entity.FolderId
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@ExperimentalCoroutinesApi
@Composable
fun UploadToScreen(
    navigateToStorageFull: () -> Unit,
    navigateToCreateFolder: (parentId: FolderId) -> Unit,
    exitApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<UploadToViewModel>()
    val viewState by viewModel.viewState.collectAsStateWithLifecycle(
        initialValue = viewModel.initialViewState
    )
    val viewEvent = remember(viewModel) {
        viewModel.viewEvent(navigateToStorageFull, navigateToCreateFolder, exitApp)
    }
    val snackbarHostState = remember { ProtonSnackbarHostState() }
    val folderHighlightState = rememberFolderHighlightState()
    if (canHideOverlayWindows()) {
        HideOverlayWindowsEffect()
    }
    FolderCreatedEffect(
        flow = viewModel.folderCreatedFlow,
        onConsumed = viewModel::consumeFolderCreated,
        action = { folderId -> folderHighlightState.scrollToId = folderId },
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
        exitApp = exitApp,
        modifier = modifier,
    )
}

/** Shows each snackbar [effects] emits, with its type, reading resource texts from the resources. */
@Composable
internal fun UploadToSnackbarEffect(
    effects: Flow<SnackbarEffect>,
    snackbarHostState: ProtonSnackbarHostState,
) {
    val resources = LocalResources.current
    LaunchedEffect(effects, resources) {
        effects
            .onEach { effect ->
                when (effect) {
                    is SnackbarEffect.ShowSnackbar -> snackbarHostState.showSnackbar(
                        type = effect.type,
                        message = when (effect) {
                            is SnackbarEffect.ShowSnackbar.Message -> effect.message
                            is SnackbarEffect.ShowSnackbar.Resource -> resources.getString(effect.resource)
                        }
                    )
                }
            }
            .launchIn(this)
    }
}

@Composable
fun UploadTo(
    viewState: UploadToViewState,
    viewEvent: UploadToViewEvent,
    driveLinks: DriveLinksFlow.PagingList,
    snackbarHostState: ProtonSnackbarHostState,
    exitApp: () -> Unit,
    modifier: Modifier = Modifier,
    scrollToId: LinkId? = null,
    onScrollCompleted: () -> Unit = {},
    highlightedId: LinkId? = null,
) {
    BackHandler(enabled = viewState.isBackHandlerEnabled) { viewEvent.onTopAppBarNavigation() }

    Box(
        modifier
            .fillMaxSize()
            .systemBarsPadding()
            .testTag(UploadToScreenTestTag.screen)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TopAppBar(
                navigationIcon = painterResource(id = viewState.navigationIconResId),
                navigationContentDescription = viewState.navigationContentDescription,
                onNavigationIcon = viewEvent.onTopAppBarNavigation,
                title = viewState.title,
                isTitleEncrypted = viewState.isTitleEncrypted,
            ) {
                ActionButton(
                    modifier = Modifier.testTag(UploadToScreenTestTag.plusFolderButton),
                    icon = CorePresentation.drawable.ic_proton_folder_plus,
                    contentDescription = I18N.string.folder_option_create_folder,
                    onClick = viewEvent.onCreateFolder,
                )
            }
            SingleRowLinkNames(
                linkNames = viewState.fileNames,
                modifier = Modifier
                    .padding(horizontal = DefaultSpacing, vertical = SmallSpacing),
            )
            Files(
                modifier = Modifier.weight(1f),
                driveLinks = driveLinks,
                viewState = viewState.filesViewState,
                viewEvent = viewEvent,
                showTopAppBar = false,
                scrollToId = scrollToId,
                onScrollCompleted = onScrollCompleted,
                highlightedId = highlightedId,
            ) {}
            Row(
                Modifier
                    .align(Alignment.End)
                    .padding(SmallSpacing)
            ) {
                OutlinedButton(
                    onClick = {
                        exitApp()
                    },
                ) {
                    Text(text = stringResource(id = I18N.string.upload_to_dismiss_action))
                }

                Button(
                    modifier = Modifier
                        .conditional(!canHideOverlayWindows()) {
                            rejectObscuredTouches(viewEvent.onUploadObscured)
                        }
                        .padding(start = SmallSpacing)
                        .testTag(UploadToScreenTestTag.uploadButton),
                    onClick = { viewEvent.upload() },
                ) {
                    Text(text = stringResource(id = I18N.string.upload_title))
                }
            }

        }
        ProtonSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SingleRowLinkNames(
    linkNames: List<String>,
    modifier: Modifier = Modifier,
) {
    val numberOfLinks = linkNames.size
    if (numberOfLinks > 1) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = linkNames.filter { name -> name.isNotBlank() }.joinToString(),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = ProtonTheme.typography.defaultNorm,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = pluralStringResource(
                    id = I18N.plurals.number_of_items,
                    count = numberOfLinks,
                    numberOfLinks,
                ),
                maxLines = 1,
                style = ProtonTheme.typography.captionWeak,
                modifier = Modifier.padding(start = SmallSpacing)
            )
        }
    } else {
        Text(
            text = linkNames.joinToString(),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            style = ProtonTheme.typography.defaultNorm,
            modifier = modifier.fillMaxWidth()
        )
    }
}

// From Android 12 the system blocks touches passing through other apps' windows, so hiding
// overlays is enough; before that obscured taps on Upload are rejected and reported
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
private fun canHideOverlayWindows() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

object UploadToScreenTestTag {
    const val screen = "upload to screen"
    const val plusFolderButton = "plus folder button"
    const val uploadButton = "upload button"
}

@Preview
@Composable
private fun PreviewSingleRowFileNames() {
    SingleRowLinkNames(
        linkNames = listOf("first.jpg", "second.pdf", "third.mp4", "fourth.doc", "fifth.txt"),
    )
}
