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

package me.proton.core.drive.upgrade.hint.domain.entity

/**
 * The lowest Drive SDK versions the backend suggests and requires, from the
 * `x-pm-drive-platform-requirements` response header. Null when the backend did not send one.
 */
data class PlatformRequirements(
    val suggested: PlatformVersion? = null,
    val required: PlatformVersion? = null
) {

    /** Keeps the higher of the two values for each requirement on its own. */
    fun highest(other: PlatformRequirements): PlatformRequirements = PlatformRequirements(
        suggested = maxOfNotNull(suggested, other.suggested),
        required = maxOfNotNull(required, other.required)
    )

    companion object {
        val NONE = PlatformRequirements()
    }
}

private fun maxOfNotNull(first: PlatformVersion?, second: PlatformVersion?): PlatformVersion? = when {
    first == null -> second
    second == null -> first
    else -> maxOf(first, second)
}
