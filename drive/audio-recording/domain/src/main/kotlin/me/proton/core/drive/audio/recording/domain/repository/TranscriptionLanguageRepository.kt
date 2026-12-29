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

package me.proton.core.drive.audio.recording.domain.repository

import me.proton.core.domain.entity.UserId
import java.util.Locale

/** The language the user last transcribed in, per user. */
interface TranscriptionLanguageRepository {

    /** The last used language, or null when there is none or it cannot be read. */
    suspend fun getLastUsedLanguage(userId: UserId): Locale?

    /** Stores [locale] as the last used language. A failure to store it is logged, not thrown. */
    suspend fun setLastUsedLanguage(userId: UserId, locale: Locale)
}
