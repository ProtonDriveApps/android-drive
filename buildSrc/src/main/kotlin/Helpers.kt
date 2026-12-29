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

import com.android.build.api.dsl.VariantDimension
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.util.Properties
import java.util.concurrent.TimeUnit

fun String.runCommand(
    workingDir: File = File("."),
    timeoutAmount: Long = 60,
    timeoutUnit: TimeUnit = TimeUnit.SECONDS,
): String = ProcessBuilder(split("\\s(?=(?:[^'\"`]*(['\"`])[^'\"`]*\\1)*[^'\"`]*$)".toRegex()))
    .directory(workingDir)
    .redirectOutput(ProcessBuilder.Redirect.PIPE)
    .redirectError(ProcessBuilder.Redirect.PIPE)
    .start()
    .apply { waitFor(timeoutAmount, timeoutUnit) }
    .run {
        val error = errorStream.bufferedReader().readText().trim()
        if (error.isNotEmpty()) {
            throw IOException(error)
        }
        inputStream.bufferedReader().readText().trim()
    }

// A configuration cache input when obtained at configuration time; wired into a task input property, it is a task input.
abstract class CommandValueSource : ValueSource<String, CommandValueSource.Parameters> {
    interface Parameters : ValueSourceParameters {
        val command: Property<String>
        val workingDir: DirectoryProperty
    }

    override fun obtain(): String = parameters.command.get().runCommand(parameters.workingDir.get().asFile)
}

fun Project.commandOutput(command: String): Provider<String> =
    providers.of(CommandValueSource::class.java) {
        parameters.command.set(command)
        parameters.workingDir.set(rootDir)
    }

// Coverage instrumentation costs every local app edit and unit test run; CI always reports it.
val Project.isCoverageEnabled: Boolean
    get() = isCoverageEnabled(
        ci = providers.environmentVariable("CI").isPresent,
        property = providers.gradleProperty(COVERAGE_PROPERTY).orNull,
    )

const val COVERAGE_PROPERTY = "me.proton.drive.coverage"

internal fun isCoverageEnabled(ci: Boolean, property: String?) = ci || property.toBoolean()

// Outside buildSrc, so a version bump does not change the build logic classpath.
val Project.appVersionName: String
    get() {
        val file = layout.projectDirectory.file("app-version.properties")
        val text = requireNotNull(providers.fileContents(file).asText.orNull) { "$file not found" }
        val versionName = Properties().apply { load(StringReader(text)) }.getProperty("versionName")?.trim().orEmpty()
        require(versionName.isNotEmpty()) { "versionName missing from $file" }
        require(versionName.none(Char::isWhitespace)) { "versionName in $file contains whitespace: \"$versionName\"" }
        return versionName
    }

fun File.findModules(recursive: Boolean = false): Iterable<String> {
    val blacklist = setOf(
        ".git",
        ".gradle",
        ".idea",
        "buildSrc",
        "config",
        "build",
        "src"
    )

    // Sorted: listFiles order depends on the checkout and would reorder the aggregators' classpaths, and their cache keys.
    fun File.childrenDirectories() =
        listFiles { _, name -> name !in blacklist }!!.filter { it.isDirectory }.sortedBy { it.name }

    fun File.isProject() =
        File(this, "settings.gradle.kts").exists() || File(this, "settings.gradle").exists()

    fun File.isModule() = !isProject() &&
            File(this, "build.gradle.kts").exists() || File(this, "build.gradle").exists()

    val modules = mutableSetOf<String>()

    fun File.find(name: String? = null, includeModules: Boolean = true): List<File> = childrenDirectories().flatMap {
        val newName = (name ?: "") + it.name
        when {
            it.isProject() -> if (recursive) it.find("$newName:", includeModules = false) else emptySet()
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

fun VariantDimension.setAssetLinksResValue(host: String) {
    resValue(
        type = "string", name = "asset_statements",
        value = """
            [{
              "relation": ["delegate_permission/common.handle_all_urls", "delegate_permission/common.get_login_creds"],
              "target": { "namespace": "web", "site": "https://$host" }
            }]
        """.trimIndent()
    )
}
