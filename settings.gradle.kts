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

rootProject.name = "ProtonDrive"

fun File.findModules(recursive: Boolean = false): Iterable<String> {
    val blacklist = setOf(
        ".git",
        ".gradle",
        ".idea",
        "buildSrc",
        "config",
        "build",
        "proton-libs",
        "src"
    )

    fun File.childrenDirectories() =
        listFiles { _, name -> name !in blacklist }!!.filter { it.isDirectory }

    fun File.isProject() =
        File(this, "settings.gradle.kts").exists() || File(this, "settings.gradle").exists()

    fun File.isModule() = !isProject() &&
            File(this, "build.gradle.kts").exists() || File(this, "build.gradle").exists()

    val modules = mutableSetOf<String>()

    fun File.find(name: String? = null, includeModules: Boolean = true): List<File> =
        childrenDirectories().flatMap {
            val newName = (name ?: "") + it.name
            when {
                it.isProject() -> if (recursive) it.find(
                    "$newName:",
                    includeModules = false
                ) else emptySet()

                it.isModule() && includeModules -> {
                    modules += ":$newName"
                    it.find("$newName:")
                }

                else -> if (recursive) it.find("$newName:") else emptySet()
            }
        }

    find()

    return modules
}

rootDir.findModules(true).forEach { module -> include(module) }

pluginManagement {
    repositories {
        providers.environmentVariable("INTERNAL_REPOSITORY").orNull?.let { path ->
            maven { url = uri(path) }
        }
        gradlePluginPortal()
    }
}

plugins {
    id("me.proton.core.gradle-plugins.include-core-build") version "1.3.0"
    id("com.gradle.develocity") version "4.6.1"
}

develocity {
    buildScan {
        val publishBuildScan = providers.environmentVariable("BUILD_SCAN_PUBLISH")
            .map { it.isNotEmpty() }
            .orElse(false)
        publishing.onlyIf { publishBuildScan.get() }
        // CI runners can be killed before a background upload finishes.
        uploadInBackground = !providers.environmentVariable("CI").isPresent
        termsOfUseUrl = "https://gradle.com/help/legal-terms-of-use"
        termsOfUseAgree = "yes"
        // 3.x did not capture them; keeps input file paths and hashes out of public scans.
        capture {
            fileFingerprints = false
            resourceUsage = true
        }
    }
}

buildCache {
    local {
        isEnabled = !providers.environmentVariable("CI_SERVER").isPresent
    }
    providers.environmentVariable("BUILD_CACHE_URL").orNull?.let { buildCacheUrl ->
        remote<HttpBuildCache> {
            isPush = providers.environmentVariable("CI_SERVER").isPresent
            url = uri(buildCacheUrl)
        }
    }
}

includeCoreBuild {}

val driveSdkPath = extra.properties["me.proton.drive.sdk.path"] as String?
if (driveSdkPath != null) {
    includeBuild(driveSdkPath) {
        dependencySubstitution {
            substitute(module("me.proton.drive:sdk")).using(project(":sdk"))
        }
    }
}
