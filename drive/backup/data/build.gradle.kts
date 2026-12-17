/*
 * Copyright (c) 2023 Proton AG.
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
    namespace = "me.proton.core.drive.backup.data"
}

driveModule(
    hilt = true,
    workManager = true,
    socialTest = true,
    unitTestResources = true,
) {
    api(project(":drive:backup:domain"))
    api(project(":drive:base:data"))
    api(project(":drive:base:presentation")) // for Throwable.log
    api(project(":drive:link-upload:data"))
    api(project(":drive:share:data"))
    api(project(":drive:upload:data"))
    api(project(":drive:worker:data"))
    implementation(project(":drive:telemetry:domain"))
    implementation(libs.androidx.lifecycle.livedata.ktx)
    testImplementation(project(":drive:db-test"))
    testImplementation(project(":drive:db"))
}
