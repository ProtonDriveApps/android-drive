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

package me.proton.core.drive.audio.recording.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import me.proton.core.compose.theme.ProtonDimens
import me.proton.core.compose.theme.ProtonTheme
import me.proton.core.compose.theme.defaultNorm
import me.proton.core.drive.audio.recording.presentation.extension.languageName
import me.proton.core.drive.audio.recording.presentation.extension.sortedByLanguageName
import me.proton.core.drive.base.presentation.component.ProtonAlertDialog
import me.proton.core.drive.base.presentation.component.ProtonAlertDialogButton
import me.proton.core.drive.base.presentation.theme.DriveTheme
import java.util.Locale
import me.proton.core.drive.i18n.R as I18N

/** Picks the transcription language among [languages], in alphabetical order; [language] is selected. */
@Composable
fun TranscriptionLanguageDialog(
    language: Locale,
    languages: List<Locale>,
    onLanguageSelected: (Locale) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayLocale = LocalConfiguration.current.locales[0]
    val sorted = remember(languages, displayLocale) { languages.sortedByLanguageName(displayLocale) }
    ProtonAlertDialog(
        onDismissRequest = onDismiss,
        titleResId = I18N.string.audio_recording_language_picker_title,
        confirmButton = {
            ProtonAlertDialogButton(
                titleResId = I18N.string.common_cancel_action,
                onClick = onDismiss
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .selectableGroup()
                    .verticalScroll(rememberScrollState())
            ) {
                sorted.forEach { locale ->
                    LanguageItem(
                        name = locale.languageName(displayLocale),
                        isSelected = locale == language,
                        onClick = { onLanguageSelected(locale) }
                    )
                }
            }
        },
        modifier = modifier
    )
}

@Composable
private fun LanguageItem(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = ProtonDimens.SmallSpacing),
        horizontalArrangement = Arrangement.spacedBy(ProtonDimens.SmallSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Text(text = name, style = ProtonTheme.typography.defaultNorm)
    }
}

@Preview
@Composable
fun TranscriptionLanguageDialogPreview() {
    DriveTheme {
        TranscriptionLanguageDialog(
            language = Locale.forLanguageTag("en-US"),
            languages = listOf("en-US", "de-DE", "fr-FR", "es-ES", "it-IT", "ja-JP").map(Locale::forLanguageTag),
            onLanguageSelected = {},
            onDismiss = {}
        )
    }
}
