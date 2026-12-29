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
 * A Drive SDK version as the platform requirements of RFC 0045 compare it: major, minor and patch,
 * without any suffix (`0.34.0-rust` is 0.34.0).
 */
data class PlatformVersion(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<PlatformVersion> {

    override fun compareTo(other: PlatformVersion): Int =
        compareValuesBy(this, other, PlatformVersion::major, PlatformVersion::minor, PlatformVersion::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private const val VERSION_PARTS = 3
        private val versionPrefix = Regex("""^(\d+)\.(\d+)\.(\d+)""")

        /**
         * Reads the version a value starts with, or returns null when it does not start with three
         * dot-separated numbers that each fit in an [Int]. Anything after the patch number is ignored.
         */
        fun parse(value: String): PlatformVersion? = versionPrefix.find(value)
            ?.groupValues
            ?.drop(1)
            ?.mapNotNull(String::toIntOrNull)
            ?.takeIf { numbers -> numbers.size == VERSION_PARTS }
            ?.let { (major, minor, patch) -> PlatformVersion(major, minor, patch) }
    }
}
