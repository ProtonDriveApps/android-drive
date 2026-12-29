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

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

// CI merge request builds pass arm64-v8a only, the ABI of the Firebase Test Lab devices.
const val ABI_FILTERS_PROPERTY = "me.proton.drive.ci.abiFilters"

/** The ABIs listed in [ABI_FILTERS_PROPERTY], or null when it is not set. */
val Project.ciAbiFilters: List<String>?
    get() = abiFilters(providers.gradleProperty(ABI_FILTERS_PROPERTY).orNull)

internal fun abiFilters(property: String?): List<String>? = property
    ?.split(",")
    ?.map(String::trim)
    ?.filter(String::isNotEmpty)
    ?.also { require(it.isNotEmpty()) { "$ABI_FILTERS_PROPERTY lists no ABI" } }

/** The app's ABIs: those in [ABI_FILTERS_PROPERTY], else every ABI the Drive SDK supports. */
val Project.appAbiFilters: List<String>
    get() = appAbiFilters(providers.gradleProperty(ABI_FILTERS_PROPERTY).orNull)

internal fun appAbiFilters(property: String?): List<String> = abiFilters(property) ?: listOf(
    // x86 will never be supported by drive SDK
    "x86_64",
    "armeabi-v7a",
    "arm64-v8a",
)

/** Library test APKs package the native libraries of every dependency, so they follow [ABI_FILTERS_PROPERTY] too. */
fun Project.filterLibraryAbis() {
    filterLibraryAbis(ciAbiFilters)
}

internal fun Project.filterLibraryAbis(abis: List<String>?) {
    if (abis == null) return
    pluginManager.withPlugin("com.android.library") {
        extensions.configure<LibraryExtension> {
            defaultConfig.ndk.abiFilters += abis
        }
    }
}
