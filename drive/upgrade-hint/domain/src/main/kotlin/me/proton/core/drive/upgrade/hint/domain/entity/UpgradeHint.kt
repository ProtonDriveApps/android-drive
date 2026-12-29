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

/** What the app tells the user about updating it. */
sealed interface UpgradeHint {

    /** Nothing to tell. */
    data object None : UpgradeHint

    /** The app's Drive SDK is older than the suggested [version]; the user can snooze the hint. */
    data class Suggested(val version: PlatformVersion) : UpgradeHint

    /** Responses required [features] the app does not support; the user can snooze the hint. */
    data class Feature(val features: FeatureRequirements) : UpgradeHint

    /** The app's Drive SDK is older than the required [version]; the app may not work properly. */
    data class Required(val version: PlatformVersion) : UpgradeHint
}
