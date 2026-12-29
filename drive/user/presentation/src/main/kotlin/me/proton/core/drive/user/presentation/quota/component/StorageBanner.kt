/*
 * Copyright (c) 2023 Proton AG.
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

package me.proton.core.drive.user.presentation.quota.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.drive.base.presentation.component.ActionBanner
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.user.domain.entity.QuotaLevel
import me.proton.core.drive.user.presentation.quota.extension.toState
import me.proton.core.drive.user.presentation.quota.viewevent.StorageQuotasViewEvent
import me.proton.core.drive.user.presentation.quota.viewmodel.StorageQuotasViewModel
import me.proton.core.drive.user.presentation.quota.viewstate.QuotaViewState

@Composable
fun StorageBanner(
    isVisible: Boolean,
    onGetStorage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = hiltViewModel<StorageQuotasViewModel>()
    val viewState by viewModel.viewState
        .collectAsStateWithLifecycle(initialValue = null)
    val viewEvent = remember {
        viewModel.viewEvent(
            getStorage = onGetStorage,
        )
    }
    AnimatedVisibility(
        modifier = modifier,
        visible = viewState != null && isVisible,
        enter = EnterTransition.None,
        exit = shrinkVertically() + fadeOut(),
    ) {
        viewState?.let { state ->
            StorageBanner(
                state,
                viewEvent,
            )
        }
    }
}

@Composable
fun StorageBanner(
    viewState: QuotaViewState,
    viewEvent: StorageQuotasViewEvent,
    modifier: Modifier = Modifier,
) {
    StorageBanner(
        modifier = modifier,
        iconResId = viewState.iconResId,
        iconTint = when (viewState.level) {
            QuotaViewState.Level.ERROR -> ProtonTheme.colors.notificationError
            QuotaViewState.Level.WARNING -> ProtonTheme.colors.notificationWarning
            QuotaViewState.Level.INFO -> ProtonTheme.colors.iconWeak
        },
        title = viewState.title,
        canDismiss = viewState.canDismiss,
        actionLabel = viewState.actionLabel,
        getStorage = viewEvent.onGetStorage,
        onDismiss = { viewEvent.onCancel(viewState.level) },
    )
}

@Composable
fun StorageBanner(
    iconResId: Int,
    iconTint: Color,
    title: AnnotatedString,
    canDismiss: Boolean,
    getStorage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String,
) {
    ActionBanner(
        iconResId = iconResId,
        iconTint = iconTint,
        title = title,
        actionLabel = actionLabel,
        onAction = getStorage,
        onDismiss = onDismiss.takeIf { canDismiss },
        modifier = modifier
    )
}

@Preview
@Composable
fun InfoStorageBannerPreview() {
    DriveTheme {
        StorageBanner(
            viewState = QuotaLevel.INFO.toState(LocalContext.current)!!,
            viewEvent = object : StorageQuotasViewEvent {},
        )
    }
}

@Preview
@Composable
fun WarningStorageBannerPreview() {
    DriveTheme {
        StorageBanner(
            viewState = QuotaLevel.WARNING.toState(LocalContext.current)!!,
            viewEvent = object : StorageQuotasViewEvent {},
        )
    }
}

@Preview
@Composable
fun ErrorStorageBannerPreview() {
    DriveTheme {
        StorageBanner(
            viewState = QuotaLevel.ERROR.toState(LocalContext.current)!!,
            viewEvent = object : StorageQuotasViewEvent {},
        )
    }
}
