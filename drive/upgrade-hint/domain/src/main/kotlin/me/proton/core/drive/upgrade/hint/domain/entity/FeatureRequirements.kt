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
 * Drive features as RFC 0045 numbers them: bit `n` of the `drive` bitmap is feature `1 shl n`. Used
 * for the features a response requires (the `x-pm-drive-requirements` header) and for those the app
 * supports. The bitmap holds 63 bits, so it is never negative. Only drive features are handled for
 * now; the `photos` and `docs` bitmaps come later.
 */
data class FeatureRequirements(
    val drive: Long = 0
) {

    init {
        require(drive >= 0) { "Feature bitmaps hold 63 bits" }
    }

    val isEmpty: Boolean get() = drive == 0L

    /** The features in either. */
    operator fun plus(other: FeatureRequirements): FeatureRequirements = FeatureRequirements(
        drive = drive or other.drive
    )

    /** These features without those in [other]. */
    operator fun minus(other: FeatureRequirements): FeatureRequirements = FeatureRequirements(
        drive = drive and other.drive.inv()
    )

    companion object {
        val NONE = FeatureRequirements()
    }
}
