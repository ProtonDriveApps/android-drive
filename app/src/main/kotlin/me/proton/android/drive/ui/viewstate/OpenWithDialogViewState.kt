/*
 * Copyright (c) 2026 Proton AG.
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
package me.proton.android.drive.ui.viewstate

import androidx.compose.runtime.Immutable

/**
 * [isDone]: the dialog closes, because the run ended (launched, failed, or the file could not be
 * found), or it did not start (restored, Open with disabled), or the app locked. A closing state
 * carries nothing of the file.
 */
@Immutable
data class OpenWithDialogViewState(
    val title: String,
    val openWith: OpenWithViewState,
    val isDone: Boolean,
)
