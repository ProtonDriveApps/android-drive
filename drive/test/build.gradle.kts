import studio.forface.easygradle.dsl.testImplementation

/*
 * Copyright (c) 2023-2024 Proton AG.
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
apply(plugin = "com.google.devtools.ksp")
apply(plugin = "kotlinx-serialization")

android {
    namespace = "me.proton.core.drive.test"
    defaultConfig {
        minSdk = Config.minSdk
        compileSdk = Config.compileSdk
        // The drive SDK exposes a "crypto" flavor dimension (go/rust) that this
        // module doesn't declare, so pick the "rust" variant.
        missingDimensionStrategy("crypto", "rust")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("test").resources.srcDirs(File(rootDir, "drive/test/resources"))
    }

}

extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.core.domain)
    api(libs.core.featureFlag.data)
    implementation(libs.core.account.dagger)
    implementation(libs.core.accountManager.dagger) {
        exclude("me.proton.core", "notification-dagger")
        exclude("me.proton.core", "notification-presentation")
        exclude("me.proton.core", "account-recovery-presentation-compose")
        exclude("me.proton.core", "auth-presentation")
    }
    implementation(libs.core.accountRecovery.dagger)
    implementation(libs.core.crypto.dagger)
    implementation(libs.core.featureFlag.dagger)
    implementation(libs.core.key.dagger)
    implementation(libs.core.user.dagger)
    implementation(libs.core.userSettings.dagger) {
        exclude("me.proton.core", "account-manager-presentation")
        exclude("me.proton.core", "user-settings-presentation")
    }
    implementation(libs.core.utilAndroidDatetime) {
        exclude("me.proton.core", "presentation")
    }
    implementation(libs.core.observability.dagger)
    implementation(libs.core.telemetry)
    implementation(libs.core.test.kotlin)
    api(libs.mockwebserver)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.work.testing)
    api(libs.kotlinx.serialization.json)
    api(project(":drive:base:domain"))
    implementation(project(":drive:crypto:data"))
    implementation(project(":drive:crypto-base:data"))
    implementation(project(":drive:event-manager:data"))
    implementation(project(":drive:entitlement:data"))
    implementation(project(":drive:user:data"))
    implementation(project(":drive:trash:data"))
    api(project(":drive:db-test"))
    implementation(project(":drive:db"))
    implementation(project(":drive:key:data"))
    implementation(project(":drive:observability:data"))

    implementation(libs.dagger.hilt.android)
    implementation(libs.dagger.hilt.android.testing)
    add("ksp", libs.dagger.hilt.compiler)
    add("ksp", libs.androidx.hilt.compiler)

    implementation(libs.androidx.test.core.ktx)
    api(libs.junit)

    testImplementation(libs.robolectric)
    testImplementation(libs.dagger.hilt.android.testing)
    add("kspTest", libs.dagger.hilt.compiler)
}
