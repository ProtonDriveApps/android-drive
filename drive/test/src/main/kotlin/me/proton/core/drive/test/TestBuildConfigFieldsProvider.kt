/*
 * Copyright (c) 2024 Proton AG.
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

package me.proton.core.drive.test

import me.proton.core.drive.base.domain.entity.BuildConfigFields
import me.proton.core.drive.base.domain.provider.BuildConfigFieldsProvider
import javax.inject.Inject

class TestBuildConfigFieldsProvider @Inject constructor() : BuildConfigFieldsProvider {
    override val buildConfigFields: BuildConfigFields
        get() = BuildConfigFields(
            appVersionName = "x.y.z-test",
            sdkVersionName = sdkVersionName,
        )

    companion object {
        const val DEFAULT_SDK_VERSION_NAME = "a.b.c-test"

        /** The Drive SDK version the app reports in tests; [DriveRule] resets it before each test. */
        var sdkVersionName: String = DEFAULT_SDK_VERSION_NAME
    }
}
