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

package me.proton.core.drive.pending.upload.presentation.viewstate

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.Flow
import me.proton.core.drive.base.domain.entity.Percentage

@Immutable
data class PendingUploadsViewState(
    val title: String,
    val isInSelectionMode: Boolean,
    val isLoading: Boolean,
    val items: List<PendingUploadItem>,
    val actions: List<PendingUploadsAction>,
    val deleteConfirmationCount: Int?,
    val error: PendingUploadsError? = null,
    val options: PendingUploadItemOptions? = null
)

@Immutable
data class PendingUploadItemOptions(
    val item: PendingUploadItem,
    val actions: List<PendingUploadsAction>
)

@Immutable
data class PendingUploadsError(
    val message: String,
    @StringRes val actionResId: Int?,
)

@Immutable
data class PendingUploadItem(
    val id: String,
    val name: String,
    @DrawableRes val iconResId: Int,
    val size: String,
    val destination: String?,
    val state: PendingUploadItemState?,
    val isSelected: Boolean,
)

sealed interface PendingUploadItemState {
    data object Waiting : PendingUploadItemState
    data class Uploading(val progress: Flow<Percentage>?) : PendingUploadItemState
    data class Failed(@StringRes val reasonResId: Int) : PendingUploadItemState
    data object Cancelled : PendingUploadItemState
}
