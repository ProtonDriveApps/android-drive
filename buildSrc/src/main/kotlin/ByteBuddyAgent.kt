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

import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.withType
import org.gradle.process.CommandLineArgumentProvider

/**
 * Loads the Byte Buddy agent of each test classpath at JVM startup, so MockK uses it instead of
 * attaching one at runtime, which needs the test JVM to still handle SIGQUIT.
 */
fun Project.loadByteBuddyAgentAtStartup() {
    tasks.withType<Test>().configureEach {
        val agent = objects.fileCollection().from({ classpath }).filter { it.name.startsWith("byte-buddy-agent-") }
        jvmArgumentProviders.add(ByteBuddyAgentArgument(agent))
    }
}

class ByteBuddyAgentArgument(@get:Classpath val agent: FileCollection) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = agent.files.map { "-javaagent:${it.absolutePath}" }
}
