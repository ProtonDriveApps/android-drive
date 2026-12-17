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

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.drive.base.presentation.component.ProtonSettingsToggleItem
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.i18n.R as I18N

/**
 * The "Load remote images automatically" setting of Markdown previews, with the same title and
 * hint as the toggle in the preview's banner. [onToggle] receives the new value.
 */
@Composable
fun LoadRemoteImagesSettingToggleItem(
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ProtonSettingsToggleItem(
        modifier = modifier,
        name = stringResource(id = I18N.string.preview_markdown_images_load_automatically),
        hint = stringResource(id = I18N.string.preview_markdown_images_load_automatically_hint),
        value = isEnabled,
        onToggle = onToggle,
    )
}

/** The screenshot tests ignore a preview's uiMode: the theme is set explicitly. */
@Composable
private fun RemoteImagesSettingPreview(isEnabled: Boolean, isDark: Boolean) {
    DriveTheme(isDark = isDark) {
        Surface {
            LoadRemoteImagesSettingToggleItem(isEnabled = isEnabled, onToggle = {})
        }
    }
}

@Preview
@Composable
fun RemoteImagesSettingOnLightPreview() = RemoteImagesSettingPreview(isEnabled = true, isDark = false)

@Preview
@Composable
fun RemoteImagesSettingOnDarkPreview() = RemoteImagesSettingPreview(isEnabled = true, isDark = true)

@Preview
@Composable
fun RemoteImagesSettingOffLightPreview() = RemoteImagesSettingPreview(isEnabled = false, isDark = false)

@Preview
@Composable
fun RemoteImagesSettingOffDarkPreview() = RemoteImagesSettingPreview(isEnabled = false, isDark = true)
