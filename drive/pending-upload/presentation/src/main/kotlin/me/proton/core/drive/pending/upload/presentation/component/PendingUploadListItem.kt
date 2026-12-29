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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import me.proton.core.compose.theme.ProtonDimens.DefaultButtonMinHeight
import me.proton.core.compose.theme.ProtonDimens.DefaultSpacing
import me.proton.core.compose.theme.ProtonDimens.ExtraSmallSpacing
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.captionWeak
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.drive.base.domain.entity.Percentage
import me.proton.core.drive.base.domain.extension.toPercentString
import me.proton.core.drive.base.presentation.component.CircleSelection
import me.proton.core.drive.base.presentation.component.LinearProgressIndicator
import me.proton.core.drive.base.presentation.extension.currentLocale
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItem
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItemState
import me.proton.core.drive.base.presentation.R as BasePresentation
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PendingUploadListItem(
    item: PendingUploadItem,
    isInSelectionMode: Boolean,
    onClick: (String) -> Unit,
    onMoreOptions: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = if (item.isSelected) ProtonTheme.colors.backgroundSecondary else Color.Transparent
            )
            .combinedClickable(
                onClick = { onClick(item.id) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick(item.id)
                },
            )
            .testTag(PendingUploadsTestTag.item),
        contentAlignment = Alignment.BottomStart,
    ) {
        val progress = (item.state as? PendingUploadItemState.Uploading)?.progress?.let { progressFlow ->
            val value by progressFlow.collectAsStateWithLifecycle(initialValue = null)
            value
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ListItemHeight)
                .padding(start = DefaultSpacing, end = EndPadding)
                .padding(vertical = VerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                modifier = Modifier.size(IconSize),
                painter = painterResource(id = item.iconResId),
                contentDescription = null,
            )
            Details(
                item = item,
                progress = progress,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = DefaultSpacing),
            )
            if (isInSelectionMode) {
                Box(
                    modifier = Modifier.size(DefaultButtonMinHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    CircleSelection(isSelected = item.isSelected)
                }
            } else {
                IconButton(
                    modifier = Modifier.testTag(PendingUploadsTestTag.moreButton),
                    onClick = { onMoreOptions(item.id) }
                ) {
                    Icon(
                        painter = painterResource(id = CorePresentation.drawable.ic_proton_three_dots_vertical),
                        contentDescription = stringResource(I18N.string.common_more),
                        tint = ProtonTheme.colors.interactionStrongNorm
                    )
                }
            }
        }
        if (item.state is PendingUploadItemState.Uploading) {
            LinearProgressIndicator(
                modifier = Modifier.padding(start = ProgressStartPadding, end = DefaultSpacing),
                progress = progress?.value,
                height = ProgressHeight,
            )
        }
    }
}

@Composable
private fun Details(
    item: PendingUploadItem,
    progress: Percentage?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = item.name,
            style = ProtonTheme.typography.defaultNorm,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
        Text(
            text = item.details(),
            style = ProtonTheme.typography.captionWeak,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = ExtraSmallSpacing),
        )
        item.state?.let { state ->
            Text(
                text = state.description(progress),
                style = ProtonTheme.typography.captionWeak,
                color = if (state is PendingUploadItemState.Failed) {
                    ProtonTheme.colors.notificationError
                } else {
                    ProtonTheme.colors.textWeak
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = ExtraSmallSpacing)
                    .testTag(PendingUploadsTestTag.itemState),
            )
        }
    }
}

@Composable
internal fun PendingUploadItem.details(): String = destination?.let { destination ->
    stringResource(I18N.string.pending_uploads_details_with_destination, size, destination)
} ?: size

@Composable
private fun PendingUploadItemState.description(progress: Percentage?): String = when (this) {
    PendingUploadItemState.Waiting -> stringResource(I18N.string.pending_uploads_state_waiting)
    is PendingUploadItemState.Uploading -> progress?.let {
        stringResource(
            I18N.string.pending_uploads_state_uploading_with_progress,
            progress.toPercentString(LocalContext.current.currentLocale),
        )
    } ?: stringResource(I18N.string.pending_uploads_state_uploading)
    is PendingUploadItemState.Failed -> stringResource(reasonResId)
    PendingUploadItemState.Cancelled -> stringResource(I18N.string.pending_uploads_state_cancelled)
}

private val ListItemHeight = 64.dp
private val IconSize = 40.dp
private val EndPadding = 12.dp
private val VerticalPadding = 10.dp
private val ProgressStartPadding = 72.dp
private val ProgressHeight = 3.dp

@Preview
@Composable
fun PendingUploadItemWaitingPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem,
    )
}

@Preview
@Composable
fun PendingUploadItemUploadingPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem.copy(state = PendingUploadItemState.Uploading(flowOf(Percentage(45)))),
    )
}

@Preview
@Composable
fun PendingUploadItemNoProgressPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem.copy(state = PendingUploadItemState.Uploading(emptyFlow())),
    )
}

@Preview
@Composable
fun PendingUploadItemFailedPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem.copy(
            state = PendingUploadItemState.Failed(I18N.string.pending_uploads_state_failed_drive_storage),
        ),
    )
}

@Preview
@Composable
fun PendingUploadItemCancelledPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem.copy(state = PendingUploadItemState.Cancelled),
    )
}

@Preview
@Composable
fun PendingUploadItemNoStatePreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem.copy(state = null, destination = null),
    )
}

@Preview
@Composable
fun PendingUploadItemSelectedPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem.copy(isSelected = true),
        isInSelectionMode = true,
    )
}

@Preview
@Composable
fun PendingUploadItemUnselectedPreview() {
    PendingUploadListItemPreview(
        item = PreviewPendingUploadItem,
        isInSelectionMode = true,
    )
}

@Composable
private fun PendingUploadListItemPreview(item: PendingUploadItem, isInSelectionMode: Boolean = false) {
    DriveTheme {
        Surface {
            PendingUploadListItem(
                item = item,
                isInSelectionMode = isInSelectionMode,
                onClick = {},
                onMoreOptions = {}
            )
        }
    }
}

internal val PreviewPendingUploadItem = PendingUploadItem(
    id = "id",
    name = "Holiday photo.jpg",
    iconResId = BasePresentation.drawable.ic_image_48,
    size = "2.4 MB",
    destination = "My files",
    state = PendingUploadItemState.Waiting,
    isSelected = false,
)
