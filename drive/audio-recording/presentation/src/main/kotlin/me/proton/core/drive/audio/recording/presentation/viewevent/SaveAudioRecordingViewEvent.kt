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

package me.proton.core.drive.audio.recording.presentation.viewevent

import java.util.Locale

interface SaveAudioRecordingViewEvent {
    val onNameChanged: (String) -> Unit
    val onAudioToggled: () -> Unit
    val onTextToggled: () -> Unit
    val onLanguageClicked: () -> Unit
    val onLanguageSelected: (Locale) -> Unit
    val onDismissLanguagePicker: () -> Unit
    val onTranscriptChanged: (String) -> Unit
    val onRetryTranscription: () -> Unit
    val onDone: () -> Unit
    val onClose: () -> Unit
    val onConfirmDiscard: () -> Unit
    val onDismissDiscard: () -> Unit
}
