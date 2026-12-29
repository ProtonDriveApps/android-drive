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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import me.proton.core.compose.theme.ProtonDimens.CounterIconSize
import me.proton.core.compose.theme.ProtonDimens.ExtraSmallSpacing
import me.proton.core.compose.theme.ProtonDimens.SmallSpacing
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.drive.base.presentation.component.ProtonSettingsItem
import me.proton.core.drive.base.presentation.theme.DriveTheme
import me.proton.core.drive.i18n.R as I18N

@Composable
fun PendingUploadsSettingsItem(
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ProtonSettingsItem(
        modifier = modifier,
        name = stringResource(id = I18N.string.settings_pending_uploads_entry),
        hint = stringResource(id = I18N.string.settings_pending_uploads_description),
        trailingContent = if (count > 0) {
            { PendingUploadsCount(count) }
        } else {
            null
        },
        onClick = onClick
    )
}

@Composable
private fun PendingUploadsCount(count: Int, modifier: Modifier = Modifier) {
    Text(
        text = if (count > MAX_SHOWN_COUNT) {
            stringResource(id = I18N.string.settings_pending_uploads_count_above, MAX_SHOWN_COUNT.toString())
        } else {
            count.toString()
        },
        color = Color.White,
        textAlign = TextAlign.Center,
        style = ProtonTheme.typography.captionRegular,
        modifier = modifier
            .padding(start = SmallSpacing)
            .testTag(PendingUploadsSettingsItemTestTag.count)
            .circleBackground(color = ProtonTheme.colors.interactionNorm)
            .defaultMinSize(minWidth = CounterIconSize, minHeight = CounterIconSize)
            .padding(horizontal = ExtraSmallSpacing)
            .wrapContentHeight(Alignment.CenterVertically)
    )
}

private fun Modifier.circleBackground(color: Color) = this
    .background(color = color, shape = CircleShape)
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val width = maxOf(placeable.width, placeable.height)
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(width, placeable.height) {
            placeable.placeRelative(x = (width - placeable.width) / 2, y = 0)
        }
    }

private const val MAX_SHOWN_COUNT = 99

object PendingUploadsSettingsItemTestTag {
    const val count = "pending uploads count"
}

@Preview
@Composable
fun PendingUploadsSettingsItemPreview() {
    DriveTheme {
        Surface {
            Column {
                PendingUploadsSettingsItem(count = 0, onClick = {})
                PendingUploadsSettingsItem(count = 3, onClick = {})
                PendingUploadsSettingsItem(count = 42, onClick = {})
                PendingUploadsSettingsItem(count = 99, onClick = {})
                PendingUploadsSettingsItem(count = 1234, onClick = {})
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)
                ) {
                    PendingUploadsSettingsItem(count = 3, onClick = {})
                }
            }
        }
    }
}
