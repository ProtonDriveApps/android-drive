/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Drive.
 *
 * Proton Drive is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Drive is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Drive.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.android.drive.provider

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import me.proton.android.drive.BuildConfig
import me.proton.android.drive.R
import me.proton.android.drive.di.ApplicationModule
import me.proton.core.configuration.EnvironmentConfiguration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BuildConfigurationProviderTest {

    @Test
    fun `dev builds send the git hash in the app version header`() {
        val provider = BuildConfigurationProvider(EnvironmentConfiguration.fromClass(), gitHash = "abc1234")

        assertEquals("${BuildConfig.APP_VERSION_HEADER}-dev+abc1234", provider.appVersionHeader)
    }

    @Test
    fun `the app module sends the build's git hash in the app version header`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val provider = ApplicationModule.provideBuildConfigurationProvider(context, EnvironmentConfiguration.fromClass())

        assertEquals(
            "${BuildConfig.APP_VERSION_HEADER}-dev+${context.getString(R.string.git_hash)}",
            provider.appVersionHeader,
        )
    }
}
