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
package me.proton.core.drive.settings.presentation.component

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import me.proton.core.drive.base.presentation.component.ProtonSettingsHeader
import me.proton.core.drive.base.presentation.component.ProtonSettingsItem
import me.proton.core.drive.base.presentation.component.ProtonSettingsToggleItem
import me.proton.core.drive.settings.presentation.event.DebugSettingsViewEvent
import me.proton.core.drive.settings.presentation.state.DebugSettingsViewState
import me.proton.core.drive.i18n.R as I18N

@Immutable
data class DebugSettingsStateAndEvent(
    val viewState: DebugSettingsViewState,
    val viewEvent: DebugSettingsViewEvent,
)

@Composable
fun DebugSettings(
    viewState: DebugSettingsViewState,
    viewEvent: DebugSettingsViewEvent,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
    ) {
        ProtonSettingsHeader(title = I18N.string.debug_settings_section)

        var showChangeEnvironmentDialog by remember { mutableStateOf(false) }
        ProtonSettingsItem(
            name = stringResource(id = I18N.string.debug_settings_change_environment),
            hint = stringResource(id = I18N.string.debug_settings_change_environment_description),
        ) {
            showChangeEnvironmentDialog = true
        }
        if (showChangeEnvironmentDialog) {
            ChangeEnvironmentDialog(
                host = viewState.host,
                baseUrl = viewState.baseUrl,
                onDismiss = { showChangeEnvironmentDialog = false },
                onApply = { host, baseUrl ->
                    showChangeEnvironmentDialog = false
                    viewEvent.onApplyEnvironmentChange(host, baseUrl)
                },
            )
        }

        EditableSettingsEntry(
            label = I18N.string.debug_settings_app_version_header,
            value = viewState.appVersionHeader,
            onUpdate = viewEvent.onUpdateAppVersionHeader
        )
        EditableSettingsEntry(
            label = I18N.string.debug_settings_feature_flag_fresh_duration,
            value = viewState.featureFlagFreshDuration,
            onUpdate = viewEvent.onUpdateFeatureFlagFreshDuration
        )
        EditableSettingsEntry(
            label = I18N.string.debug_settings_thumbnail_batch_timeout,
            value = viewState.thumbnailBatchTimeout,
            onUpdate = viewEvent.onUpdateThumbnailBatchTimeout
        )
        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_use_exception_message),
            hint = stringResource(id = I18N.string.debug_settings_use_exception_message_description),
            value = viewState.useExceptionMessage,
        ) { useExceptionMessage ->
            viewEvent.onToggleUseExceptionMessage(useExceptionMessage)
        }
        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_send_photo_tags_in_commit),
            hint = stringResource(id = I18N.string.debug_settings_send_photo_tags_in_commit_description),
            value = viewState.sendPhotoTagsInCommit,
        ) { sendPhotoTagsInCommit ->
            viewEvent.onToggleSendPhotoTagsInCommit(sendPhotoTagsInCommit)
        }

        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_log_to_file),
            hint = stringResource(id = I18N.string.debug_settings_log_to_file_description),
            value = viewState.logToFileEnabled,
        ) { logToFileEnabled ->
            viewEvent.onToggleLogToFileEnabled(logToFileEnabled)
        }

        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_allow_backup_deleted_files),
            hint = stringResource(id = I18N.string.debug_settings_allow_backup_deleted_files_description),
            value = viewState.allowBackupDeletedFiles,
        ) { allowBackupDeletedFileEnabled ->
            viewEvent.onToggleAllowBackupDeletedFile(allowBackupDeletedFileEnabled)
        }

        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_upgrade_hint_simulate_suggested),
            hint = stringResource(id = I18N.string.debug_settings_upgrade_hint_simulate_suggested_description),
            value = viewState.upgradeHintSimulateSuggested
        ) { simulate ->
            viewEvent.onToggleUpgradeHintSimulateSuggested(simulate)
        }

        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_upgrade_hint_simulate_required),
            hint = stringResource(id = I18N.string.debug_settings_upgrade_hint_simulate_required_description),
            value = viewState.upgradeHintSimulateRequired
        ) { simulate ->
            viewEvent.onToggleUpgradeHintSimulateRequired(simulate)
        }

        ProtonSettingsToggleItem(
            name = stringResource(id = I18N.string.debug_settings_upgrade_hint_simulate_feature),
            hint = stringResource(id = I18N.string.debug_settings_upgrade_hint_simulate_feature_description),
            value = viewState.upgradeHintSimulateFeature
        ) { simulate ->
            viewEvent.onToggleUpgradeHintSimulateFeature(simulate)
        }

        val localContext = LocalContext.current
        ProtonSettingsItem(
            name = stringResource(id = I18N.string.debug_settings_send_log),
        ) {
            viewEvent.sendDebugLog(localContext)
        }

        ProtonSettingsItem(
            name = stringResource(id = I18N.string.debug_settings_reset),
            hint = stringResource(id = I18N.string.debug_settings_reset_description),
        ) {
            viewEvent.onReset()
        }

    }
}
