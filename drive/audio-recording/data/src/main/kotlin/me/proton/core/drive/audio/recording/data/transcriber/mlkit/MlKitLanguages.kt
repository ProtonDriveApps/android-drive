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

package me.proton.core.drive.audio.recording.data.transcriber.mlkit

import java.util.Locale

/** A language ML Kit can transcribe: the [tag] ML Kit takes and the [locale] the app shows. */
internal data class MlKitLanguage(val tag: String, val locale: Locale)

/**
 * The Basic-mode languages listed in ML Kit's documentation for `genai-speech-recognition`
 * 1.0.0-alpha2. Mandarin (`cmn`) is shown as Chinese (`zh`) with the same script and region, so it
 * matches the app's Chinese locales.
 */
internal val MLKIT_LANGUAGES: List<MlKitLanguage> = listOf(
    "en-US" to "en-US",
    "cmn-Hans-CN" to "zh-Hans-CN",
    "cmn-Hant-TW" to "zh-Hant-TW",
    "de-DE" to "de-DE",
    "es-ES" to "es-ES",
    "fr-FR" to "fr-FR",
    "hi-IN" to "hi-IN",
    "it-IT" to "it-IT",
    "ja-JP" to "ja-JP",
    "ko-KR" to "ko-KR",
    "pl-PL" to "pl-PL",
    "pt-BR" to "pt-BR",
    "ru-RU" to "ru-RU",
    "tr-TR" to "tr-TR",
    "vi-VN" to "vi-VN"
).map { (tag, locale) -> MlKitLanguage(tag, Locale.forLanguageTag(locale)) }
