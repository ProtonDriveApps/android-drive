/*
 * Copyright (c) 2023-2024 Proton AG.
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

import com.android.build.api.dsl.ApplicationProductFlavor
import com.android.build.gradle.internal.dsl.BaseAppModuleExtension
import configuration.extensions.protonEnvironment
import java.util.Properties

plugins {
    id("com.android.application")
    id("dagger.hilt.android.plugin")
    id("kotlin-parcelize")
    id("androidx.baselineprofile")
    id("io.sentry.android.gradle")
    id("me.proton.core.gradle-plugins.environment-config") version "1.3.0"
}

val archivesVersion = appVersionName
val archivesBaseName = "ProtonDrive-$archivesVersion"

base {
    archivesName.set(archivesBaseName)
}

baselineProfile {
    mergeIntoMain = true
    saveInSrc = true
    automaticGenerationDuringBuild = false
    dexLayoutOptimization = true

    variants {
        create("devRelease") {
            from(project(":baselineprofile"))
        }
    }
}

tasks.register("getArchivesName") {
    val archivesName = archivesBaseName
    doLast {
        println("[ARCHIVES_NAME]$archivesName")
    }
}

tasks.register("getArchivesVersion") {
    val versionName = archivesVersion
    doLast {
        println("[ARCHIVES_VERSION]$versionName")
    }
}

driveModule(
    hilt = true,
    room = true,
    compose = true,
    workManager = true,
    serialization = true,
    buildConfig = true,
    unitTestResources = true,
) {
    implementation(project(":app-lock"))
    implementation(project(":app-ui-settings"))
    implementation(project(":drive"))
    implementation(project(":verifier"))
    implementation(project(":photos"))
    implementation(project(":document-scanner"))

    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.compose.foundationLayout)
    implementation(libs.androidx.dataStore.core)
    implementation(libs.androidx.dataStore.preferences)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.webkit)
    implementation(libs.bundles.accompanist)
    implementation(libs.bundles.core)
    implementation(libs.drive.sdk)
    implementation(libs.google.play.review)
    implementation(libs.lottie.compose)
    implementation(libs.material)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.okhttpLoggingInterceptor)
    implementation(libs.sentry)
    implementation(libs.timber)
    implementation(libs.treessence)
    implementation(libs.ufc.android.payment.billing.google)
    implementation(libs.ufc.android.payment.ui)

    androidTestImplementation(libs.dagger.hilt.android.testing)
    add("kspAndroidTest", libs.dagger.hilt.android.compiler)

    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)

    testImplementation(project(":drive:db-test"))
    testImplementation(project(":drive:test"))
    testImplementation(testFixtures(project(":app-ui-settings")))
    testImplementation(testFixtures(project(":drive:audio-recording:domain")))
    testImplementation(testFixtures(project(":drive:feature-flag:domain")))
    testImplementation(testFixtures(project(":drive:files:presentation")))
    testImplementation(libs.androidx.compose.ui.test.junit)
    testImplementation(libs.androidx.compose.uiTestManifest)
    androidTestImplementation(libs.androidx.navigation.compose)
    androidTestImplementation(libs.androidx.test.espresso.contrib)
    androidTestImplementation(libs.bundles.core.test)
    androidTestImplementation(libs.fusion)
    androidTestImplementation(libs.okhttpLoggingInterceptor)
    androidTestImplementation(project(":drive:backup:data"))
    androidTestImplementation(libs.core.test.android.test.rule)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.kotlin.reflect)
    androidTestUtil(libs.androidx.test.orchestrator)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // Configuration
    releaseImplementation(libs.core.config.dagger.staticDefaults)
    debugImplementation(libs.core.config.dagger.contentResolver)
}

val privateProperties = Properties().apply {
    try {
        load(rootDir.resolve("private.properties").inputStream())
    } catch (exception: java.io.FileNotFoundException) {
        // Provide empty properties to allow the app to be built without secrets
        logger.warn("private.properties not loaded, building without it: ${exception.message}")
        Properties()
    }
}

// A plain Drive SDK version is the Go crypto build; every flavor must use the rust one.
check(libs.versions.drive.sdk.get().endsWith("-rust")) {
    "drive-sdk in gradle/libs.versions.toml must be a \"-rust\" version, got ${libs.versions.drive.sdk.get()}"
}

android {
    namespace = "me.proton.android.drive"

    // CI sets minified to run the instrumented tests against R8 with the release rules.
    testBuildType = providers.gradleProperty("me.proton.drive.testBuildType").getOrElse("debug")

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        animationsDisabled = true
        managedDevices {
            localDevices {
                create("pixel2api30") {
                    device = "Pixel 2"
                    apiLevel = 30
                    systemImageSource = "aosp"
                }
            }
        }
    }

    // driveModule only adds src/uiTest/kotlin, which javac never compiles.
    sourceSets {
        getByName("androidTest").java.directories += "src/uiTest/java"
    }

    // A resource, not BuildConfig or versionName, so a new commit doesn't recompile the app; fixed locally so checkouts keep app tasks up to date.
    val gitHash = if (providers.environmentVariable("CI").isPresent) {
        commandOutput("git rev-parse --short HEAD").get()
    } else {
        "local"
    }
    val proxyToken = privateProperties.getProperty("PROXY_TOKEN", "")

    defaultConfig {
        protonEnvironment {
            host = "proton.me"
            apiPrefix = "drive-api"

            // Should be replaced with 'userProxy=true' after TPE-511 is fixed
            buildConfigField("String", "proxyToken", "\"$proxyToken\"")
        }
        ndk {
            abiFilters += appAbiFilters
        }
        androidLocales(Config.resourceConfigurations)

        buildConfigField("String", "APP_VERSION_HEADER", "\"android-drive@$versionName\"")
        buildConfigField("String", "FLAVOR_DEVELOPMENT", "\"dev\"")
        buildConfigField("String", "FLAVOR_ALPHA", "\"alpha\"")
        buildConfigField("String", "FLAVOR_BETA", "\"beta\"")
        buildConfigField("String", "FLAVOR_PRODUCTION", "\"prod\"")
        buildConfigField("String", "SENTRY_DSN", "\"${System.getenv("DRIVE_SENTRY_DSN").orEmpty()}\"")
        buildConfigField("String", "ACCOUNT_SENTRY_DSN", "\"${System.getenv("ACCOUNT_SENTRY_DSN").orEmpty()}\"")
        resValue("string", "git_hash", gitHash)
        buildConfigField("String", "SDK_VERSION_NAME", "\"${libs.versions.drive.sdk.get()}\"")
        buildConfigField("boolean", "DEBUG_TOOLS", "false")

        setAssetLinksResValue("proton.me")

        testInstrumentationRunner = "me.proton.android.drive.ui.HiltTestRunner"
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        testInstrumentationRunnerArguments["proxyToken"] = proxyToken
        val androidConfig = System.getenv("ANDROID_CONFIG")
        if (androidConfig != null) {
            testInstrumentationRunnerArguments["androidConfig"] = androidConfig
        }
    }
    flavorDimensions.add("default")
    productFlavors {
        create("dev") {
            versionCode = 1
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            isDefault = true

            val testEnvironment = System.getenv("TEST_ENV_DOMAIN")
            val dynamicEnvironment = privateProperties.getProperty("HOST", "proton.black")
            val environment = testEnvironment ?: dynamicEnvironment

            protonEnvironment {
                if (environment.startsWith("10.0.2.2")) {
                    baseUrl = "http://$environment"
                } else {
                    host = environment
                    apiPrefix = "drive-api"
                }
            }

            testInstrumentationRunnerArguments["clearPackageData"] = "true"
            if (environment.startsWith("10.0.2.2")) {
                testInstrumentationRunnerArguments["baseUrl"] = "http://$environment"
            } else {
                testInstrumentationRunnerArguments["host"] = environment
            }

            // If running on gitlab CI
            if (!System.getenv("CI_SERVER_NAME").isNullOrEmpty()) {
                generateEnvFile(testBuildType)
            }
            androidLocales(Config.supportedResourceConfigurations)

            setAssetLinksResValue(environment)
        }
        create("alpha") {
            buildConfigField("boolean", "DEBUG_TOOLS", "true")
            androidLocales(Config.incubatingResourceConfigurations)
        }
        create("beta")
        create("prod")
    }

    buildFeatures {
        viewBinding = true // required by Core presentation
        resValues = true
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "DEBUG_TOOLS", "true")
        }
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    hilt {
        enableAggregatingTask = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }

    packaging {
        jniLibs {
            // JNA ships these ABIs, which abiFilters drops and no current NDK can strip.
            excludes += listOf("lib/armeabi/**", "lib/mips/**", "lib/mips64/**")
        }
    }

    lint {
        abortOnError = true
        checkDependencies = providers.gradleProperty("me.proton.drive.lint.checkDependencies").orNull.toBoolean()
    }

    androidResources {
        generateLocaleConfig = true
    }
}

// The plugin only bakes the ProGuard UUID into minified builds; CI uploads the mappings in a separate job.
sentry {
    autoInstallation.enabled.set(false)
    autoUploadProguardMapping.set(false)
    uploadNativeSymbols.set(false)
    includeNativeSources.set(false)
    includeSourceContext.set(false)
    includeDependenciesReport.set(false)
    tracingInstrumentation.enabled.set(false)
    telemetry.set(false)
    ignoredBuildTypes.set(setOf("debug", "nonMinifiedRelease", "benchmarkRelease", "minified"))
}

androidComponents {
    // Created after the baseline profile plugin's finalizeDsl, so it derives no benchmark or nonMinified build type from it.
    finalizeDsl { android ->
        // Release code and rules with the debug tools and library variants the instrumented tests rely on.
        android.buildTypes.create("minified") {
            initWith(android.buildTypes.getByName("release"))
            matchingFallbacks += "debug"
            proguardFile("proguard-minified-rules.pro")
            testProguardFiles("proguard-test-rules.pro")
            buildConfigField("boolean", "DEBUG_TOOLS", "true")
            buildConfigField("String", "SENTRY_DSN", "\"\"")
            buildConfigField("String", "ACCOUNT_SENTRY_DSN", "\"\"")
        }
        android.sourceSets.getByName("minified").kotlin.directories += "src/release/kotlin"
        dependencies {
            "minifiedImplementation"(libs.core.config.dagger.contentResolver)
            "minifiedImplementation"(libs.androidx.compose.uiTestManifest)
        }
    }
    beforeVariants(selector().withBuildType("minified")) { variant ->
        variant.enable = variant.flavorName == "dev"
    }
}

keepCodeCalledByTests("minified")

// The plugin hashes the final mapping, which merge<Variant>ComposeMapping writes (getsentry/sentry-android-gradle-plugin#1129).
tasks.matching { it.name.startsWith("generateSentryProguardUuid") }.configureEach {
    mustRunAfter("merge${name.removePrefix("generateSentryProguardUuid")}ComposeMapping")
}

// Read per output, not at configuration time, so a commit keeps the configuration cache.
androidComponents {
    val commitCount = commandOutput("git rev-list --count HEAD").map(String::toInt)
    onVariants { variant ->
        val flavor = variant.flavorName.orEmpty()
        val offset = when (flavor) {
            "alpha" -> 3
            "beta" -> 2
            "prod" -> 1
            "dev" -> return@onVariants
            else -> error("No version code offset for flavor $flavor")
        }
        variant.outputs.forEach { output ->
            output.versionCode.set(commitCount.map { it * 10 + offset })
            if (flavor != "prod") {
                val versionName = output.versionName.get()
                output.versionName.set(commitCount.map { "$versionName-$flavor ($it)" })
            }
        }
    }
}

tasks.register("publishGeneratedReleaseNotes") {
    val releaseNotesDir = projectDir.resolve("src/main/play/release-notes/en-US")
    val rootDir = rootDir
    doLast {
        releaseNotesDir.mkdirs()
        val releaseNotesFile = File(releaseNotesDir, "default.txt")
        // Limit of 500 chars on Google Play console for release notes
        releaseNotesFile.writeText(
            generateChangelog(
                rootDir,
                since = System.getenv("CI_COMMIT_BEFORE_SHA")
            )
        )
    }
}

tasks.register("printGeneratedChangelog") {
    val rootDir = rootDir
    doLast {
        println(generateChangelog(rootDir, since = System.getProperty("since")))
    }
}

// environment-config 1.3.0 writes these in afterEvaluate, which a configuration cache hit skips: reading them makes a deleted or rewritten file re-configure.
afterEvaluate {
    android.productFlavors.forEach { flavor ->
        android.buildTypes.forEach { buildType ->
            val defaults = layout.buildDirectory.file(
                "generated/source/envConfig/${flavor.name}/${buildType.name}/me/proton/core/configuration/EnvironmentConfigurationDefaults.java"
            ).get().asFile
            check(defaults.isFile && defaults.readText().isNotEmpty()) { "environment-config did not generate $defaults" }
        }
    }
}

fun ApplicationProductFlavor.generateEnvFile(buildType: String) {
    val apkNameBase = "${archivesBaseName}-${name}-${buildType}"
    val commitRefName = System.getenv("CI_COMMIT_REF_NAME")
    val commitShortSha = System.getenv("CI_COMMIT_SHORT_SHA")

    val gcloudBucket = "gs://test-lab-drive-android"
    val resultsDir = "$commitRefName/$commitShortSha"
    val localPath = "app/build/outputs/apk"

    val apkName = "${apkNameBase}.apk"
    val testApkName = "${apkNameBase}-androidTest.apk"

    val localApkPath = "$localPath/${name}/$buildType/$apkName"
    val localTestApkPath = "$localPath/androidTest/${name}/$buildType/$testApkName"
    val remoteApkPath = "$gcloudBucket/$resultsDir/$apkName"
    val remoteTestApkPath = "$gcloudBucket/$resultsDir/$testApkName"

    val variables = mapOf(
        "ARCHIVES_VERSION" to archivesVersion,
        "LOCAL_APK" to localApkPath,
        "LOCAL_TEST_APK" to localTestApkPath,
        "GCLOUD_BUCKET_URL" to gcloudBucket,
        "FIREBASE_RESULT_ROOT" to resultsDir,
        "REMOTE_APK" to remoteApkPath,
        "REMOTE_TEST_APK" to remoteTestApkPath,
    )

    file(layout.buildDirectory.file("variables.env")).apply {
        mkdirs()
        delete()
        createNewFile()
        variables.forEach {
            appendText("${it.key}=${it.value}\n")
        }
    }
}

fun BaseAppModuleExtension.androidLocales(locales: List<String>) {
    androidResources {
        localeFilters.addAll(locales)
    }
}
