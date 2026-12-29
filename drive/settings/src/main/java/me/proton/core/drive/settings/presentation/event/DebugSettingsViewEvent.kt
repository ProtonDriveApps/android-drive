/*
 * Copyright (c) 2021-2023 Proton AG.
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
package me.proton.core.drive.settings.presentation.event

import android.content.Context

interface DebugSettingsViewEvent {
    val onUpdateAppVersionHeader: (String) -> Unit
    val onToggleUseExceptionMessage: (Boolean) -> Unit
    val onToggleLogToFileEnabled: (Boolean) -> Unit
    val onToggleAllowBackupDeletedFile: (Boolean) -> Unit
    val sendDebugLog: (Context) -> Unit
    val onReset: () -> Unit
    val onApplyEnvironmentChange: (host: String, baseUrl: String) -> Unit
    val onUpdateFeatureFlagFreshDuration: (String) -> Unit
    val onToggleSendPhotoTagsInCommit: (Boolean) -> Unit
    val onUpdateThumbnailBatchTimeout: (String) -> Unit
    val onToggleUpgradeHintSimulateSuggested: (Boolean) -> Unit
    val onToggleUpgradeHintSimulateRequired: (Boolean) -> Unit
    val onToggleUpgradeHintSimulateFeature: (Boolean) -> Unit
}
