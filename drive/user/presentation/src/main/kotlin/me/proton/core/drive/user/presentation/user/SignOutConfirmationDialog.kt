/*
 * Copyright (c) 2022-2023 Proton AG.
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
package me.proton.core.drive.user.presentation.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.drive.base.presentation.component.ProtonAlertDialog
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogButton
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogText
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.i18n.R as I18N

@Composable
fun SignOutConfirmationDialog(
    pendingUploads: SignOutPendingUploads,
    onRemove: () -> Unit,
    onReview: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val warning = when (pendingUploads) {
        is SignOutPendingUploads.Count -> if (pendingUploads.count > 0) {
            pluralStringResource(
                I18N.plurals.sign_out_pending_uploads_warning,
                pendingUploads.count,
                pendingUploads.count,
            )
        } else {
            null
        }
        SignOutPendingUploads.Unknown -> stringResource(I18N.string.sign_out_pending_uploads_unknown_warning)
    }
    ProtonAlertDialog(
        titleResId = I18N.string.common_sign_out,
        modifier = modifier,
        onDismissRequest = onDismiss,
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ProtonDimens.DefaultSpacing),
            ) {
                if (warning == null) {
                    ProtonAlertDialogText(textResId = I18N.string.description_remove_account)
                } else {
                    ProtonAlertDialogText(textResId = I18N.string.sign_out_pending_uploads_description)
                    ProtonAlertDialogText(text = warning)
                }
            }
        },
        confirmButton = {
            if (warning == null) {
                ProtonAlertDialogButton(
                    titleResId = I18N.string.common_ok_action,
                    onClick = onRemove,
                )
            } else {
                ProtonAlertDialogButton(
                    titleResId = I18N.string.sign_out_pending_uploads_sign_out_action,
                    onClick = onRemove,
                )
                ProtonAlertDialogButton(
                    titleResId = I18N.string.sign_out_pending_uploads_review_action,
                    onClick = onReview,
                )
            }
        },
        dismissButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.common_cancel_action,
                onClick = onDismiss,
            )
        }
    )
}

@Preview
@Composable
fun SignOutConfirmationDialogPreview() {
    DriveTheme {
        SignOutConfirmationDialog(
            pendingUploads = SignOutPendingUploads.Count(0),
            onRemove = {},
            onReview = {},
            onDismiss = {},
        )
    }
}

@Preview
@Composable
fun SignOutConfirmationDialogPendingPreview() {
    DriveTheme {
        SignOutConfirmationDialog(
            pendingUploads = SignOutPendingUploads.Count(2),
            onRemove = {},
            onReview = {},
            onDismiss = {},
        )
    }
}

@Preview
@Composable
fun SignOutConfirmationDialogUnknownPreview() {
    DriveTheme {
        SignOutConfirmationDialog(
            pendingUploads = SignOutPendingUploads.Unknown,
            onRemove = {},
            onReview = {},
            onDismiss = {},
        )
    }
}
