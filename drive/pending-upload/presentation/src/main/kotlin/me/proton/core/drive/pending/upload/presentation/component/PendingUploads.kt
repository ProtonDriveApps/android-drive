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

package me.proton.core.drive.pending.upload.presentation.component

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.flow.flowOf
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.presentation.component.ActionButton
import me.proton.core.drive.base.presentation.component.IllustratedMessage
import me.proton.core.drive.base.presentation.component.ModalBottomSheet
import me.proton.core.drive.base.presentation.component.ModalBottomSheetViewState
import me.proton.core.drive.base.presentation.component.TopAppBar
import me.proton.core.drive.base.presentation.component.list.ListError
import me.proton.core.drive.base.presentation.component.list.ListLoading
import me.proton.core.drive.base.presentation.component.rememberProtonModalBottomSheetState
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.pending.upload.presentation.viewevent.PendingUploadsViewEvent
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItemState
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsAction
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsError
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsViewState
import me.proton.core.drive.base.presentation.R as BasePresentation
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@Composable
fun PendingUploads(
    viewState: PendingUploadsViewState,
    viewEvent: PendingUploadsViewEvent,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberProtonModalBottomSheetState()
    LaunchedEffect(viewState.options) {
        if (viewState.options != null) {
            sheetState.show()
        } else {
            sheetState.hide()
        }
    }
    ModalBottomSheet(
        sheetState = sheetState,
        sheetContent = { runAction ->
            viewState.options?.let { options ->
                PendingUploadOptions(
                    options = options,
                    onAction = { action -> runAction { viewEvent.onOptionsAction(action) } },
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        },
        viewState = remember { ModalBottomSheetViewState() },
        onDismiss = viewEvent.onDismissOptions
    ) {
        PendingUploadsContent(
            viewState = viewState,
            viewEvent = viewEvent,
            modifier = modifier
        )
    }
}

@Composable
private fun PendingUploadsContent(
    viewState: PendingUploadsViewState,
    viewEvent: PendingUploadsViewEvent,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = viewState.isInSelectionMode) { viewEvent.onTopAppBarNavigation() }
    Column(modifier = modifier.testTag(PendingUploadsTestTag.screen)) {
        TopAppBar(
            navigationIcon = painterResource(
                id = if (viewState.isInSelectionMode) {
                    CorePresentation.drawable.ic_proton_cross
                } else {
                    CorePresentation.drawable.ic_arrow_back
                }
            ),
            navigationContentDescription = stringResource(
                id = if (viewState.isInSelectionMode) {
                    I18N.string.common_close_action
                } else {
                    I18N.string.common_back_action
                }
            ),
            onNavigationIcon = viewEvent.onTopAppBarNavigation,
            title = viewState.title,
            actions = {
                if (viewState.isInSelectionMode) {
                    ActionButton(
                        icon = CorePresentation.drawable.ic_proton_check_triple,
                        contentDescription = I18N.string.content_description_select_all,
                        onClick = viewEvent.onSelectAll,
                    )
                }
                viewState.actions.forEach { action ->
                    ActionButton(
                        icon = action.iconResId,
                        contentDescription = action.contentDescriptionResId,
                        onClick = { viewEvent.onAction(action) },
                    )
                }
            },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            when {
                viewState.isLoading -> ListLoading()
                viewState.error != null -> ListError(
                    message = viewState.error.message,
                    actionResId = viewState.error.actionResId,
                    modifier = Modifier.testTag(PendingUploadsTestTag.error),
                    onAction = viewEvent.onRetry,
                )
                viewState.items.isEmpty() -> PendingUploadsEmpty()
                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(PendingUploadsTestTag.content),
                ) {
                    items(
                        items = viewState.items,
                        key = { item -> item.id },
                    ) { item ->
                        PendingUploadListItem(
                            item = item,
                            isInSelectionMode = viewState.isInSelectionMode,
                            onClick = viewEvent.onItem,
                            onMoreOptions = viewEvent.onMoreOptions
                        )
                    }
                }
            }
        }
    }
    viewState.deleteConfirmationCount?.let { count ->
        ConfirmDeletePendingUploadsDialog(
            count = count,
            onConfirm = viewEvent.onConfirmDelete,
            onDismiss = viewEvent.onDismissDelete,
        )
    }
}

@Composable
private fun PendingUploadsEmpty(modifier: Modifier = Modifier) {
    IllustratedMessage(
        imageResId = BasePresentation.drawable.empty_folder_daynight,
        titleResId = I18N.string.pending_uploads_empty_title,
        descriptionResId = I18N.string.pending_uploads_empty_description,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag(PendingUploadsTestTag.empty),
    )
}

object PendingUploadsTestTag {
    const val screen = "pending uploads screen"
    const val content = "pending uploads content"
    const val empty = "pending uploads empty"
    const val error = "pending uploads error"
    const val item = "pending uploads item"
    const val itemState = "pending uploads item state"
    const val moreButton = "pending uploads item more button"
    const val options = "pending uploads options"
}

@Preview
@Composable
fun PendingUploadsPreview() {
    PendingUploadsPreview(
        viewState = PreviewViewState.copy(
            items = listOf(
                PreviewPendingUploadItem.copy(id = "1"),
                PreviewPendingUploadItem.copy(
                    id = "2",
                    name = "Report.pdf",
                    iconResId = BasePresentation.drawable.ic_pdf_48,
                    state = PendingUploadItemState.Uploading(flowOf(Percentage(60))),
                ),
                PreviewPendingUploadItem.copy(
                    id = "3",
                    name = "Scan.pdf",
                    iconResId = BasePresentation.drawable.ic_pdf_48,
                    state = PendingUploadItemState.Failed(I18N.string.pending_uploads_state_failed),
                ),
                PreviewPendingUploadItem.copy(
                    id = "4",
                    name = "Notes.txt",
                    iconResId = BasePresentation.drawable.ic_text_48,
                    destination = null,
                    state = null,
                ),
            ),
        ),
    )
}

@Preview
@Composable
fun PendingUploadsSelectionPreview() {
    PendingUploadsPreview(
        viewState = PreviewViewState.copy(
            title = "1 selected",
            isInSelectionMode = true,
            items = listOf(
                PreviewPendingUploadItem.copy(id = "1", isSelected = true),
                PreviewPendingUploadItem.copy(
                    id = "2",
                    name = "Scan.pdf",
                    iconResId = BasePresentation.drawable.ic_pdf_48,
                    state = PendingUploadItemState.Cancelled,
                ),
            ),
            actions = PendingUploadsAction.entries,
        ),
    )
}

@Preview
@Composable
fun PendingUploadsUploadingPreview() {
    PendingUploadsPreview(
        viewState = PreviewViewState.copy(
            title = "1 selected",
            isInSelectionMode = true,
            items = listOf(
                PreviewPendingUploadItem.copy(
                    id = "1",
                    state = PendingUploadItemState.Uploading(flowOf(Percentage(60))),
                    isSelected = true,
                ),
            ),
            actions = listOf(PendingUploadsAction.EXPORT, PendingUploadsAction.DELETE),
        ),
    )
}

@Preview
@Composable
fun PendingUploadsEmptyPreview() {
    PendingUploadsPreview(viewState = PreviewViewState)
}

@Preview
@Composable
fun PendingUploadsErrorPreview() {
    PendingUploadsPreview(
        viewState = PreviewViewState.copy(
            error = PendingUploadsError(
                message = "Something went wrong, please try again later",
                actionResId = I18N.string.common_retry_action,
            ),
        ),
    )
}

@Composable
private fun PendingUploadsPreview(viewState: PendingUploadsViewState) {
    DriveTheme {
        Surface {
            PendingUploads(
                viewState = viewState,
                viewEvent = PreviewViewEvent,
            )
        }
    }
}

private val PreviewViewState = PendingUploadsViewState(
    title = "Pending uploads",
    isInSelectionMode = false,
    isLoading = false,
    items = emptyList(),
    actions = emptyList(),
    deleteConfirmationCount = null,
)

private val PreviewViewEvent = object : PendingUploadsViewEvent {
    override val onTopAppBarNavigation = {}
    override val onItem = { _: String -> }
    override val onSelectAll = {}
    override val onAction = { _: PendingUploadsAction -> }
    override val onConfirmDelete = {}
    override val onDismissDelete = {}
    override val onRetry = {}
    override val onMoreOptions = { _: String -> }
    override val onOptionsAction = { _: PendingUploadsAction -> }
    override val onDismissOptions = {}
}
