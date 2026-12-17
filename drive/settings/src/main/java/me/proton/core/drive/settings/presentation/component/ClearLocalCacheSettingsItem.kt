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

package me.proton.core.drive.settings.presentation.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.drive.base.domain.extension.MiB
import me.proton.core.drive.base.presentation.component.ProtonSettingsItem
import me.proton.core.drive.base.presentation.extension.asHumanReadableString
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.settings.presentation.state.LocalCacheSize
import me.proton.core.drive.i18n.R as I18N

@Composable
fun ClearLocalCacheSettingsItem(
    localCacheSize: LocalCacheSize,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ProtonSettingsItem(
        modifier = modifier,
        name = stringResource(id = I18N.string.settings_clear_local_cache_entry),
        hint = when (localCacheSize) {
            LocalCacheSize.Calculating -> stringResource(id = I18N.string.settings_clear_local_cache_calculating)
            is LocalCacheSize.Known -> stringResource(
                id = I18N.string.settings_clear_local_cache_used,
                localCacheSize.size.asHumanReadableString(LocalContext.current)
            )
            LocalCacheSize.Unknown -> null
        },
        onClick = onClick
    )
}

@Preview
@Composable
fun ClearLocalCacheSettingsItemPreview() {
    DriveTheme {
        Surface {
            Column {
                ClearLocalCacheSettingsItem(localCacheSize = LocalCacheSize.Calculating, onClick = {})
                ClearLocalCacheSettingsItem(localCacheSize = LocalCacheSize.Known(234.MiB), onClick = {})
                ClearLocalCacheSettingsItem(localCacheSize = LocalCacheSize.Unknown, onClick = {})
            }
        }
    }
}
