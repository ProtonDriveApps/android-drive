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

package me.proton.core.drive.pending.upload.presentation.viewevent

import me.proton.core.drive.pending.upload.presentation.viewstate.PendingUploadsAction

interface PendingUploadsViewEvent {
    val onTopAppBarNavigation: () -> Unit
    val onItem: (id: String) -> Unit
    val onSelectAll: () -> Unit
    val onAction: (PendingUploadsAction) -> Unit
    val onConfirmDelete: () -> Unit
    val onDismissDelete: () -> Unit
    val onRetry: () -> Unit
    val onMoreOptions: (id: String) -> Unit
    val onOptionsAction: (PendingUploadsAction) -> Unit
    val onDismissOptions: () -> Unit
}
