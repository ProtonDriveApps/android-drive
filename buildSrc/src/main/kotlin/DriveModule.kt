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

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasHostTestsBuilder
import com.android.build.api.variant.HostTestBuilder
import com.android.build.api.variant.VariantBuilder
import com.android.build.gradle.TestedExtension
import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.artifacts.dsl.DependencyHandler
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.findByType
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import java.io.File

@Suppress("LongMethod")
fun Project.driveModule(
    hilt: Boolean = false,
    serialization: Boolean = false,
    room: Boolean = false,
    workManager: Boolean = false,
    compose: Boolean = false,
    includeSubmodules: Boolean = false,
    i18n: Boolean = false,
    socialTest: Boolean = false,
    showkase: Boolean = false,
    ksp: Boolean = showkase || hilt || socialTest || room,
    buildConfig: Boolean = false,
    enableTestFixtures: Boolean = false,
    unitTestResources: Boolean = false,
    dependencies: DependencyHandler.() -> Unit = {},
) {
    val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
    if (ksp) {
        apply(plugin = "com.google.devtools.ksp")
    }
    if (compose) {
        apply(plugin = "org.jetbrains.kotlin.plugin.compose")
    }
    // Library modules need the plugin only for Hilt test roots; :app applies it in its own plugins block.
    if (hilt && socialTest) {
        apply(plugin = "dagger.hilt.android.plugin")
    }
    if (serialization) {
        apply(plugin = "kotlinx-serialization")
    }
    apply(plugin = "me.proton.drive.delete-test")

    val coverage = isCoverageEnabled

    extensions.findByType<ApplicationExtension>()?.apply {
        compileSdk = Config.compileSdk

        defaultConfig {
            applicationId = Config.applicationId
            versionName = appVersionName
        }

        buildTypes {
            debug {
                isMinifyEnabled = false
                isDebuggable = true
                enableUnitTestCoverage = coverage
                enableAndroidTestCoverage = coverage
            }
            release {
                isMinifyEnabled = true
                //isShrinkResources = true // should be replaced by useResourceShrinker
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
                )
            }
        }

        buildFeatures {
            this.compose = compose
            this.buildConfig = buildConfig
        }

        packaging {
            resources.excludes.add("META-INF/licenses/**")
            resources.excludes.add("META-INF/LICENSE*")
            resources.excludes.add("META-INF/AL2.0")
            resources.excludes.add("META-INF/LGPL2.1")
            resources.excludes.add("licenses/*.txt")
            resources.excludes.add("licenses/*.xml")
        }

        configureJvmTarget()
    }

    extensions.findByType<LibraryExtension>()?.apply {
        compileSdk = Config.compileSdk

        if (enableTestFixtures) {
            testFixtures {
                enable = true
            }
        }

        buildTypes {
            debug {
                enableUnitTestCoverage = coverage
                enableAndroidTestCoverage = coverage
            }
            release {
                isMinifyEnabled = false
            }
        }
        buildFeatures {
            this.compose = compose
            this.buildConfig = buildConfig
        }

        packaging {
            resources.excludes.add("META-INF/licenses/**")
            resources.excludes.add("META-INF/LICENSE*")
            resources.excludes.add("META-INF/AL2.0")
            resources.excludes.add("META-INF/LGPL2.1")
            resources.excludes.add("licenses/*.txt")
            resources.excludes.add("licenses/*.xml")
        }

        configureJvmTarget()
    }

    if (extensions.findByType<LibraryExtension>() != null) {
        configureMutationTesting()
    }

    if (showkase) {
        extensions.findByType<KspExtension>()?.arg("skipPrivatePreviews", "true")
    }
    if (room) {
        extensions.findByType<KspExtension>()?.arg("room.schemaLocation", "$projectDir/schemas")
    }

    extensions.configure<TestedExtension> {

        defaultConfig {
            minSdk = Config.minSdk
            targetSdk = Config.targetSdk
            testInstrumentationRunner = Config.testInstrumentationRunner
            // The drive SDK exposes a "crypto" flavor dimension (go/rust) that this
            // project doesn't declare, so pick the "rust" variant.
            missingDimensionStrategy("crypto", "rust")
        }

        sourceSets {
            if (socialTest) {
                getByName("test").resources.srcDirs(File(rootDir, "drive/test/resources"))
            }
            getByName("androidTest").kotlin.directories += "src/uiTest/kotlin"
            getByName("androidTest").assets.srcDirs("src/uiTest/assets")
        }

        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }

        testOptions {
            unitTests {
                isIncludeAndroidResources = unitTestResources
            }
        }
    }

    extensions.configure<KotlinAndroidProjectExtension> {
        sourceSets.all {
            languageSettings.optIn("kotlin.RequiresOptIn")
        }
    }

    disableUnitTestsIfNoSources()

    dependencies {
        dependencies()

        add("implementation", catalog.findLibrary("kotlinx.coroutines.core").get())
        add("implementation", catalog.findLibrary("core.utilKotlin").get())
        if (compose) {
            add("debugImplementation", catalog.findLibrary("androidx.compose.uiTestManifest").get())
            if (hilt) {
                add("implementation",  catalog.findLibrary("androidx.hilt.navigation.compose").get())
            }
        }
        if (room) {
            add("ksp", catalog.findLibrary("androidx.room.compiler").get())
            add("implementation", catalog.findLibrary("core.dataRoom").get())
            add("implementation", catalog.findLibrary("androidx.room.ktx").get())
        }
        if (hilt) {
            add("implementation", catalog.findLibrary("dagger.hilt.android").get())
            add("ksp", catalog.findLibrary("dagger.hilt.compiler").get())
            add("ksp", catalog.findLibrary("androidx.hilt.compiler").get())
        }
        if (workManager) {
            if (hilt) {
                add("implementation", catalog.findLibrary("androidx.hilt.work").get())
            }
            add("implementation", catalog.findLibrary("androidx.work.runtime.ktx").get())
        }
        if (serialization) {
            add("implementation", catalog.findLibrary("kotlinx.serialization.json").get())
        }
        if (includeSubmodules) {
            val fullName = project.fullName
            projectDir.findModules().filterNot { it.endsWith("test") }.forEach { module ->
                add("api", project(":$fullName$module"))
            }
        }
        if (i18n) {
            add("implementation", project(":drive:i18n"))
        }
        if (showkase) {
            add("debugImplementation", catalog.findLibrary("showkase").get())
            add("kspDebug", catalog.findLibrary("showkaseProcessor").get())
        }

        // region Test
        add("testImplementation", catalog.findBundle("test.jvm").get())
        add("androidTestImplementation", catalog.findBundle("test.android").get())
        if (socialTest) {
            add("testImplementation", project(":drive:test"))
            add("testImplementation", catalog.findLibrary("dagger.hilt.android.testing").get())
            add("kspTest", catalog.findLibrary("dagger.hilt.compiler").get())
        }
        // endregion
    }
}

private val Project.fullName: String
    get() = "${parent?.run { if (this == rootProject) null else "$fullName:" } ?: ""}$name"

private fun Project.disableUnitTestsIfNoSources() {
    val hasUnitTestSources = file("src")
        .listFiles { file -> file.isDirectory && file.name.startsWith("test") && !file.name.startsWith("testFixtures") }
        .orEmpty()
        .any { dir -> dir.walk().any { it.isFile } }
    if (hasUnitTestSources) return

    val androidComponents = extensions.findByName("androidComponents") as? AndroidComponentsExtension<*, *, *>
    androidComponents?.beforeVariants { variantBuilder: VariantBuilder ->
        if (variantBuilder is HasHostTestsBuilder) {
            variantBuilder.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = false
        }
    }
}

fun Project.configureJvmTarget(target: JvmTarget = JvmTarget.JVM_17) {
    extensions.configure<KotlinAndroidProjectExtension> {
        compilerOptions {
            jvmTarget.set(target)
        }
    }
}
