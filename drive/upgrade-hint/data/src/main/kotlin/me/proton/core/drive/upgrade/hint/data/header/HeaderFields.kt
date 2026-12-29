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

package me.proton.core.drive.upgrade.hint.data.header

import java.util.Locale

private val whitespace = Regex("""\s+""")

/**
 * The fields of an RFC 0045 response header: space-separated `key=value` tokens in any order, keys
 * lowercased, malformed tokens left out, the last of a repeated key kept.
 */
internal fun String.toHeaderFields(): Map<String, String> = trim()
    .split(whitespace)
    .mapNotNull { token -> token.toKeyValue() }
    .toMap()

private fun String.toKeyValue(): Pair<String, String>? {
    val parts = split('=')
    if (parts.size != 2) return null
    val key = parts[0].trim().lowercase(Locale.ROOT)
    val value = parts[1].trim()
    return if (key.isEmpty() || value.isEmpty()) null else key to value
}
