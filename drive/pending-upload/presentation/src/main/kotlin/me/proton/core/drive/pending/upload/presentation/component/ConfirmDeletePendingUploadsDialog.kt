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

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.drive.base.presentation.component.ProtonAlertDialog
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogButton
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogText
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.i18n.R as I18N

@Composable
fun ConfirmDeletePendingUploadsDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ProtonAlertDialog(
        modifier = modifier,
        title = pluralStringResource(I18N.plurals.pending_uploads_delete_confirmation_title, count, count),
        text = {
            ProtonAlertDialogText(
                text = pluralStringResource(I18N.plurals.pending_uploads_delete_confirmation_message, count, count),
            )
        },
        onDismissRequest = onDismiss,
        dismissButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.pending_uploads_delete_confirmation_dismiss_action,
                onClick = onDismiss,
            )
        },
        confirmButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.pending_uploads_delete_confirmation_confirm_action,
                onClick = onConfirm,
            )
        },
    )
}

@Preview
@Composable
fun ConfirmDeletePendingUploadsPreview() {
    DriveTheme {
        ConfirmDeletePendingUploadsDialog(
            count = 2,
            onConfirm = {},
            onDismiss = {},
        )
    }
}
