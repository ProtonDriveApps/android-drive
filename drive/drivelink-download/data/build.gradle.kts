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
    namespace = "me.proton.core.drive.drivelink.download.data"
}

driveModule(
    hilt = true,
    room = true,
    workManager = true,
    buildConfig = true,
    socialTest = true,
    enableTestFixtures = true
) {
    api(project(":drive:drivelink-download:domain"))

    implementation(project(":drive:base:data"))
    implementation(project(":drive:drivelink:data"))
    implementation(project(":drive:file:base:domain"))
    implementation(project(":drive:link:data"))
    implementation(project(":drive:link-node:domain"))
    implementation(project(":drive:link-trash:domain"))
    implementation(project(":drive:observability:data"))
    implementation(project(":drive:thumbnail:domain"))
    implementation(project(":drive:volume:data"))
    implementation(project(":drive:worker:data"))
    implementation(project(":verifier:data"))
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.core.crypto)
    implementation(libs.core.network)
    implementation(libs.core.presentation)

    testImplementation(testFixtures(project(":drive:files:presentation")))
    testImplementation(project(":drive:db"))
}
