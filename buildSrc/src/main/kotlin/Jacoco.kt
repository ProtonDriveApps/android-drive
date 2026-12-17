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

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter

// The variants `dev debug unit test` runs: library debug and app devDebug.
private val coverageReportTaskNames = setOf("createDebugUnitTestCoverageReport", "createDevDebugUnitTestCoverageReport")

private fun coverageVariant(reportTaskName: String) = reportTaskName
    .removePrefix("create")
    .removeSuffix("UnitTestCoverageReport")
    .replaceFirstChar { it.lowercase() }

/** The report tasks to check, realized only when `unitTestCoverageReport` runs: other builds never read them. */
internal fun reportsToCheck(root: Project, isScheduled: (String) -> Boolean): List<Task> {
    if (!isScheduled(":unitTestCoverageReport")) return emptyList()
    return root.subprojects.flatMap { project ->
        project.tasks.names.filter { it in coverageReportTaskNames }.map { project.tasks.getByName(it) }
    }
}

/** Disables the coverage reports that, or whose unit test task, are not part of this build, e.g. excluded with `-x`. */
internal fun disableReportsWithoutTests(tasks: Collection<Task>, isScheduled: (Task) -> Boolean) {
    tasks.filter { it.name in coverageReportTaskNames }.forEach { report ->
        val variant = coverageVariant(report.name).replaceFirstChar { it.uppercase() }
        if (!isScheduled(report)) {
            report.enabled = false
            return@forEach
        }
        val test = report.project.tasks.findByName("test${variant}UnitTest")
        if (test == null || !isScheduled(test)) report.enabled = false
    }
}

/** Root project only: AGP's unit test coverage in every module, summed by `unitTestCoverageReport`. */
class UnitTestCoveragePlugin : Plugin<Project> {

    override fun apply(project: Project) {
        check(project == project.rootProject) { "Apply $UNIT_TEST_COVERAGE_PLUGIN_ID to the root project only" }
        project.configureUnitTestCoverage()
    }
}

private const val UNIT_TEST_COVERAGE_PLUGIN_ID = "me.proton.drive.unit-test-coverage"

/** Lets one coverage report run at a time: JaCoCo's HTML report fails with "Stream closed" when reports run in parallel. */
abstract class CoverageReportLock : BuildService<BuildServiceParameters.None>

internal const val COVERAGE_REPORT_LOCK = "coverageReportLock"

private fun Project.configureUnitTestCoverage() {
    val reportLock = gradle.sharedServices.registerIfAbsent(COVERAGE_REPORT_LOCK, CoverageReportLock::class.java) {
        maxParallelUsages.set(1)
    }
    subprojects {
        pluginManager.withPlugin("jacoco") {
            tasks.withType<Test>().configureEach {
                configure<JacocoTaskExtension> {
                    // Robolectric loads classes without a code source, which JaCoCo skips otherwise.
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
        }
        tasks.configureEach {
            if (name in coverageReportTaskNames) {
                val variant = coverageVariant(name)
                val buildDirectory = layout.buildDirectory
                usesService(reportLock)
                // AGP fails the report of a module that ran no unit tests.
                onlyIf("unit tests wrote coverage data") {
                    UnitTestCoverage.executionData(buildDirectory.get().asFile, variant).isFile
                }
            }
        }
    }

    // Without this, a report would read the coverage data an earlier build left behind.
    val root = this
    gradle.taskGraph.whenReady {
        disableReportsWithoutTests(reportsToCheck(root) { hasTask(it) }) { hasTask(it) }
    }

    val reportTasks = provider {
        subprojects.flatMap { project ->
            project.tasks.names.filter { it in coverageReportTaskNames }.map { project.tasks.named(it) }
        }
    }
    tasks.register<UnitTestCoverageReport>("unitTestCoverageReport") {
        description = "Prints the total unit test line coverage and writes Cobertura reports for GitLab."
        // The report directory layout is AGP's (app: dev/debug), so take report.xml from the task outputs.
        dependsOn(reportTasks)
        val none = objects.fileCollection()
        reports.from(
            reportTasks.map { reportTasks ->
                reportTasks.map { it.map { task -> if (task.enabled) task.outputs.files else none } }
            }
        )
        repoRoot.set(layout.projectDirectory)
        coberturaDirectory.set(layout.buildDirectory.dir("reports/unit-test-coverage"))
    }
}

abstract class UnitTestCoverageReport : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val reports: ConfigurableFileCollection

    @get:Internal
    abstract val repoRoot: DirectoryProperty

    @get:OutputDirectory
    abstract val coberturaDirectory: DirectoryProperty

    init {
        doNotTrackState("Prints the total on every run")
    }

    protected open fun print(line: String) = logger.quiet(line)

    @TaskAction
    fun aggregate() {
        val output = coberturaDirectory.get().asFile
        output.deleteRecursively()
        // Written aside and moved on success, so a failure leaves no partial coverage for GitLab to show.
        val staging = File(temporaryDir, "cobertura").apply { deleteRecursively() }
        val total = UnitTestCoverage.aggregate(
            repoRoot.get().asFile,
            staging,
            reports.asFileTree.matching { include("**/report.xml") }.files,
        )
        if (total.lines == 0L) {
            throw GradleException("No unit test coverage data found; outside CI, run with -P$COVERAGE_PROPERTY=true")
        }
        output.parentFile.mkdirs()
        check(staging.renameTo(output)) { "Cannot move $staging to $output" }
        print("Covered ${total.covered} of ${total.lines} lines")
        print(UnitTestCoverage.totalLine(total))
    }
}

/** Only files with a source in the module count, so the % covers exactly the lines the MR diff colours. */
internal object UnitTestCoverage {

    data class LineCoverage(val covered: Long, val missed: Long) {
        val lines get() = covered + missed
        val percentage get() = if (lines == 0L) 0.0 else 100.0 * covered / lines
        val rate get() = "%.4f".format(Locale.ROOT, if (lines == 0L) 0.0 else covered.toDouble() / lines)
        operator fun plus(other: LineCoverage) = LineCoverage(covered + other.covered, missed + other.missed)
    }

    private val reportPath = Regex("(.+)/build/reports/coverage/test/(.+)/report\\.xml")
    private val sourceLanguages = listOf("kotlin", "java")
    private val testSourceSetPrefixes = listOf("test", "androidTest", "uiTest")

    /** The line GitLab's `coverage:` regex in `.gitlab/tests.yml` reads. */
    fun totalLine(total: LineCoverage) = "Total coverage: %.2f".format(Locale.ROOT, total.percentage)

    /** AGP's unit test execution data for [variant] (`debug`, `devDebug`). */
    fun executionData(buildDir: File, variant: String) = File(
        buildDir,
        "outputs/unit_test_code_coverage/${variant}UnitTest/test${variant.replaceFirstChar { it.uppercase() }}UnitTest.exec",
    )

    fun aggregate(repoRoot: File, outputDir: File, reports: Collection<File>): LineCoverage {
        outputDir.mkdirs()
        return reports.filter { it.isFile }.sortedBy { it.path }.fold(LineCoverage(0, 0)) { total, report ->
            val (module, variantPath) = requireNotNull(reportPath.matchEntire(report.invariantSeparatorsPath)) {
                "Unexpected coverage report path $report"
            }.destructured
            val moduleDir = File(module)
            // A skipped report task leaves an earlier build's report.xml in place.
            val variant = variantPath.split('/').joinToString("") { it.replaceFirstChar(Char::uppercase) }
                .replaceFirstChar(Char::lowercase)
            if (!executionData(File(moduleDir, "build"), variant).isFile) return@fold total
            val sourceFiles = sourceFiles(parse(report), sourceRoots(moduleDir))
            val name = moduleDir.relativeTo(repoRoot).invariantSeparatorsPath.replace('/', '-').ifEmpty { "root" }
            File(outputDir, "$name.xml").outputStream().buffered().use { stream ->
                val writer = XMLOutputFactory.newInstance().createXMLStreamWriter(stream, "UTF-8")
                writer.writeCobertura(sourceFiles, repoRoot)
                writer.close()
            }
            total + sourceFiles.sum()
        }
    }

    private class SourceFile(val packageName: String, val file: File, val report: Element)

    private fun List<SourceFile>.sum() = fold(LineCoverage(0, 0)) { total, it -> total + it.report.lineCoverage() }

    private fun sourceFiles(report: Element, sourceRoots: List<File>): List<SourceFile> {
        val packages = report.getElementsByTagName("package")
        return (0 until packages.length).map { packages.item(it) as Element }.flatMap { jacocoPackage ->
            val packagePath = jacocoPackage.getAttribute("name")
            jacocoPackage.children("sourcefile").mapNotNull { sourceFile ->
                sourceRoots.map { File(it, "$packagePath/${sourceFile.getAttribute("name")}") }
                    .firstOrNull { it.isFile }
                    ?.let { SourceFile(packagePath.replace('/', '.'), it, sourceFile) }
            }
        }
    }

    private fun parse(report: File): Element = DocumentBuilderFactory.newInstance().apply {
        // JaCoCo's DOCTYPE names report.dtd, which is not next to the report.
        setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
    }.newDocumentBuilder().parse(report).documentElement

    private fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == tag }

    private fun Element.lineCoverage(): LineCoverage = children("counter")
        .firstOrNull { it.getAttribute("type") == "LINE" }
        ?.let { LineCoverage(it.getAttribute("covered").toLong(), it.getAttribute("missed").toLong()) }
        ?: LineCoverage(0, 0)

    // main first, so a file that also exists in another source set resolves to main.
    private fun sourceRoots(moduleDir: File): List<File> = File(moduleDir, "src").listFiles().orEmpty()
        .filter { sourceSet -> sourceSet.isDirectory && testSourceSetPrefixes.none { sourceSet.name.startsWith(it) } }
        .sortedWith(compareBy({ it.name != "main" }, { it.name }))
        .flatMap { sourceSet -> sourceLanguages.map { File(sourceSet, it) } }

    private fun XMLStreamWriter.writeCobertura(sourceFiles: List<SourceFile>, repoRoot: File) {
        writeStartDocument("UTF-8", "1.0")
        writeStartElement("coverage")
        writeAttribute("line-rate", sourceFiles.sum().rate)
        writeAttribute("branch-rate", "0.0000")
        writeAttribute("version", "1")
        writeAttribute("timestamp", "0")
        writeStartElement("packages")
        sourceFiles.groupBy { it.packageName }.forEach { (packageName, files) ->
            writeStartElement("package")
            writeAttribute("name", packageName)
            writeStartElement("classes")
            files.forEach { sourceFile ->
                writeStartElement("class")
                writeAttribute("name", "$packageName.${sourceFile.file.name}")
                writeAttribute("filename", sourceFile.file.relativeTo(repoRoot).invariantSeparatorsPath)
                writeAttribute("line-rate", sourceFile.report.lineCoverage().rate)
                writeAttribute("branch-rate", "0.0000")
                writeEmptyElement("methods")
                writeStartElement("lines")
                sourceFile.report.children("line").forEach { line ->
                    writeEmptyElement("line")
                    writeAttribute("number", line.getAttribute("nr"))
                    writeAttribute("hits", if (line.getAttribute("ci").toInt() > 0) "1" else "0")
                    writeAttribute("branch", "false")
                }
                writeEndElement()
                writeEndElement()
            }
            writeEndElement()
            writeEndElement()
        }
        writeEndElement()
        writeEndElement()
        writeEndDocument()
    }
}
