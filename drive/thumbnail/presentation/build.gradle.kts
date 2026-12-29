/*
 * Copyright (c) 2021-2023 Proton AG.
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

plugins {
    id("com.android.library")
}

android {
    namespace = "me.proton.core.drive.thumbnail.presentation"
}

driveModule(
    hilt = true,
    compose = true,
    unitTestResources = true,
) {
    api(project(":drive:base:data"))
    api(project(":drive:base:presentation"))
    api(project(":drive:crypto:domain"))
    api(project(":drive:drivelink:domain"))
    api(project(":drive:thumbnail:domain"))
    api(libs.androidx.core.core.ktx)

    implementation(project(":drive:drivelink:domain"))
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.svg)
    implementation(libs.coil.video)

    testImplementation(project(":drive:test"))
    testImplementation(libs.androidx.compose.ui.test.junit)
    testImplementation(libs.androidx.compose.uiTestManifest)
}
