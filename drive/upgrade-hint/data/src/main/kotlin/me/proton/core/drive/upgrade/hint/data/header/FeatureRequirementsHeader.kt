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

import me.proton.core.drive.upgrade.hint.domain.entity.FeatureRequirements

/**
 * The `x-pm-drive-requirements` response header of RFC 0045, for example `drive=5 photos=2`: the
 * features a response requires, one bitmap per product, written in decimal. Read with the same
 * token rules as [PlatformRequirementsHeader]. Only `drive` is read for now; `photos`, `docs` and
 * other products are left out until they are handled.
 */
object FeatureRequirementsHeader {

    const val NAME = "x-pm-drive-requirements"

    private const val KEY_DRIVE = "drive"

    /** Never throws: anything that cannot be read is left out of the result. */
    fun parse(value: String): FeatureRequirements {
        val fields = value.toHeaderFields()
        return FeatureRequirements(drive = fields[KEY_DRIVE]?.toBitmap() ?: 0)
    }

    /** Decimal digits only, and at most 63 bits: a non-negative Long. */
    private fun String.toBitmap(): Long? = takeIf { value -> value.all { char -> char in '0'..'9' } }?.toLongOrNull()
}
