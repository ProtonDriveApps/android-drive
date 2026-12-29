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

package me.proton.core.drive.audio.recording.presentation.extension

import java.text.Collator
import java.util.Locale

/**
 * The name of a transcription language in [displayLocale], as `English (United States)`, starting
 * with a capital letter as it opens a line (French names start lower case).
 */
fun Locale.languageName(displayLocale: Locale): String =
    getDisplayName(displayLocale).replaceFirstChar { first -> first.titlecase(displayLocale) }

/** The languages in the alphabetical order of their names in [displayLocale]. */
fun List<Locale>.sortedByLanguageName(displayLocale: Locale): List<Locale> {
    val collator = Collator.getInstance(displayLocale)
    return sortedWith(compareBy(collator) { locale -> locale.languageName(displayLocale) })
}
