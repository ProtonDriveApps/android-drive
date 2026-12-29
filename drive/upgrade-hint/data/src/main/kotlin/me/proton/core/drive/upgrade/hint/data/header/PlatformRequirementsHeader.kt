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

import me.proton.core.drive.upgrade.hint.domain.entity.PlatformRequirements
import me.proton.core.drive.upgrade.hint.domain.entity.PlatformVersion

/**
 * The `x-pm-drive-platform-requirements` response header of RFC 0045, for example
 * `suggested=2.3.4 required=2.2.0`. Parsed like the SDK's reference implementation
 * (`cli/src/api/apiRequirements.ts` in the SDK repository): space-separated `key=value` tokens in
 * any order, keys in any case, malformed tokens and values ignored, the last of a repeated key used.
 */
object PlatformRequirementsHeader {

    const val NAME = "x-pm-drive-platform-requirements"

    private const val KEY_SUGGESTED = "suggested"
    private const val KEY_REQUIRED = "required"

    /** Never throws: anything that cannot be read is left out of the result. */
    fun parse(value: String): PlatformRequirements {
        val fields = value.toHeaderFields()
        return PlatformRequirements(
            suggested = fields[KEY_SUGGESTED]?.let(PlatformVersion::parse),
            required = fields[KEY_REQUIRED]?.let(PlatformVersion::parse)
        )
    }
}
