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

package me.proton.core.drive.base.presentation.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.drive.i18n.R as I18N
import me.proton.core.presentation.R as CorePresentation

/**
 * A card with an icon, a message and an action button, for example the storage banner. The close
 * button is shown only when [onDismiss] is set.
 */
@Composable
fun ActionBanner(
    @DrawableRes iconResId: Int,
    iconTint: Color,
    title: AnnotatedString,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = modifier.padding(bottom = ProtonDimens.SmallSpacing)) {
            Row(
                Modifier.padding(start = containerPadding),
                Arrangement.spacedBy(ProtonDimens.SmallSpacing)
            ) {
                Icon(
                    modifier = Modifier.padding(top = containerPadding),
                    painter = painterResource(id = iconResId),
                    contentDescription = null,
                    tint = iconTint
                )
                Text(
                    modifier = Modifier
                        .weight(1F)
                        .padding(
                            top = containerPadding,
                            bottom = ProtonDimens.SmallSpacing,
                            // The close button takes the end padding's place.
                            end = if (onDismiss != null) 0.dp else containerPadding
                        ),
                    text = title,
                    style = ProtonTheme.typography.defaultNorm
                )
                if (onDismiss != null) {
                    IconButton(onClick = { onDismiss() }) {
                        Icon(
                            painter = painterResource(id = CorePresentation.drawable.ic_proton_cross),
                            contentDescription = stringResource(id = I18N.string.common_close_action)
                        )
                    }
                }
            }
            ProtonSolidButton(
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(horizontal = containerPadding),
                onClick = onAction
            ) {
                Text(
                    text = actionLabel,
                    modifier = Modifier.padding(horizontal = ProtonDimens.DefaultSpacing)
                )
            }
        }
    }
}

private val containerPadding = ProtonDimens.ListItemTextStartPadding
