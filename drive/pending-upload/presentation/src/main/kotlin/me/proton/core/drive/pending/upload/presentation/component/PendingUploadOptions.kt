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

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.drive.base.presentation.component.BottomSheetContent
import me.proton.core.drive.base.presentation.component.BottomSheetEntry
import me.proton.core.drive.base.presentation.component.OptionsHeader
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItemOptions
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadItemState
import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsAction
import me.proton.core.drive.i18n.R as I18N

@Composable
fun PendingUploadOptions(
    options: PendingUploadItemOptions,
    onAction: (PendingUploadsAction) -> Unit,
    modifier: Modifier = Modifier
) {
    BottomSheetContent(
        modifier = modifier.testTag(PendingUploadsTestTag.options),
        header = {
            OptionsHeader(
                painter = painterResource(id = options.item.iconResId),
                title = options.item.name,
                isTitleEncrypted = false,
                subtitle = options.item.details()
            )
        },
        content = {
            options.actions.forEach { action ->
                BottomSheetEntry(
                    leadingIcon = action.iconResId,
                    trailingIcon = null,
                    title = stringResource(id = action.contentDescriptionResId),
                    onClick = { onAction(action) }
                )
            }
        }
    )
}

@Preview
@Composable
fun PendingUploadOptionsPreview() {
    PendingUploadOptionsPreview(
        options = PendingUploadItemOptions(
            item = PreviewPendingUploadItem.copy(
                state = PendingUploadItemState.Failed(I18N.string.pending_uploads_state_failed)
            ),
            actions = PendingUploadsAction.entries
        )
    )
}

@Preview
@Composable
fun PendingUploadOptionsWaitingPreview() {
    PendingUploadOptionsPreview(
        options = PendingUploadItemOptions(
            item = PreviewPendingUploadItem.copy(destination = null),
            actions = listOf(PendingUploadsAction.EXPORT, PendingUploadsAction.DELETE)
        )
    )
}

@Composable
private fun PendingUploadOptionsPreview(options: PendingUploadItemOptions) {
    DriveTheme {
        Surface {
            PendingUploadOptions(
                options = options,
                onAction = {}
            )
        }
    }
}
