/*
 * Copyright (c) 2023 Proton AG.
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

plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.gradle.plugin.android)
    implementation(libs.gradle.plugin.kotlin)
    implementation(libs.gradle.plugin.ksp)
    // Needs AGP from google(), so it goes on the buildSrc classpath rather than in a plugins block.
    implementation(libs.gradle.plugin.pitest)
    implementation(libs.gradle.plugin.baselineprofile)
    implementation("com.squareup:javapoet:1.13.0") // https://github.com/google/dagger/issues/3068#issuecomment-999118496

    testImplementation(libs.junit)
}

gradlePlugin {
    plugins {
        create("deleteTest") {
            id = "me.proton.drive.delete-test"
            implementationClass = "DeleteTestPlugin"
        }
        create("unitTestCoverage") {
            id = "me.proton.drive.unit-test-coverage"
            implementationClass = "UnitTestCoveragePlugin"
        }
    }
}

repositories {
    providers.environmentVariable("INTERNAL_REPOSITORY").orNull?.let { path ->
        maven { url = uri(path) }
    }
    google()
    maven("https://plugins.gradle.org/m2/")
}
