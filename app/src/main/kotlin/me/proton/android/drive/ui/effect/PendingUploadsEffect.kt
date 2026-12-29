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

package me.proton.android.drive.ui.effect

sealed interface PendingUploadsEffect {
    data class ShowError(val message: String) : PendingUploadsEffect
    data class NavigateToDestinationPicker(val ids: Set<String>) : PendingUploadsEffect
    data object NavigateToStorageFull : PendingUploadsEffect
    data class ExportFile(val name: String, val mimeType: String) : PendingUploadsEffect
    data object ExportFiles : PendingUploadsEffect
}
