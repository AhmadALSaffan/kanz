import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/** The server address is a build setting: -Pkanz.url=https://... Without it, each platform uses its local development server. */
abstract class BuildSettingsTask : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val supportEmail: Property<String>
    @get:OutputDirectory abstract val output: DirectoryProperty
    @TaskAction fun write() {
        val safe = Regex("""[A-Za-z0-9:/@._\-]*""")
        require(url.get().matches(safe) && supportEmail.get().matches(safe)) { "Unexpected characters in kanz.url or kanz.support" }
        output.file("com/kanz/BuildSettings.kt").get().asFile.apply { parentFile.mkdirs() }.writeText(
            "package com.kanz\n\ninternal object BuildSettings {\n    const val SERVER_URL = \"${url.get()}\"\n    const val SUPPORT_EMAIL = \"${supportEmail.get()}\"\n}\n")
    }
}
/** From -Pkanz.url=..., or from local.properties, which stays out of Git. */
val localUrl = providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText.map { text -> text.lineSequence().firstOrNull { it.startsWith("kanz.url=") }?.substringAfter('=')?.trim().orEmpty() }
val buildSettings = tasks.register<BuildSettingsTask>("buildSettings") {
    url = providers.gradleProperty("kanz.url").orElse(localUrl).orElse("")
    supportEmail = providers.gradleProperty("kanz.support").orElse("")
    output = layout.buildDirectory.dir("generated/kanz")
}

room { schemaDirectory("$projectDir/schemas") }
compose.resources { packageOfResClass = "com.kanz.resources" }

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    android {
        namespace = "com.kanz.app.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    compilerOptions {
        optIn.addAll(
            "kotlin.time.ExperimentalTime", "androidx.compose.material3.ExperimentalMaterial3Api", "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.animation.ExperimentalSharedTransitionApi", "androidx.compose.animation.ExperimentalAnimationApi", "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.coroutines.FlowPreview",
        )
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    sourceSets {
        commonMain { kotlin.srcDir(buildSettings) }
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
            implementation(libs.koin.android)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.biometric)
            implementation(libs.ktor.clientOkhttp)
            implementation(libs.camerax.camera2)
            implementation(libs.camerax.lifecycle)
            implementation(libs.camerax.view)
            implementation(libs.zxing.core)
        }
        iosMain.dependencies {
            implementation(libs.ktor.clientDarwin)
        }
        commonMain.dependencies {
            api(project(":core"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.composeViewmodel)
            implementation(libs.navigation.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.ktor.clientCore)
            implementation(libs.ktor.clientAuth)
            implementation(libs.ktor.clientContentNegotiation)
            implementation(libs.ktor.serializationJson)
            implementation(libs.room.runtime)
            implementation(libs.sqlite.bundled)
            implementation(libs.datastore.preferences)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.clientMock)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.zxing.core)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.testRunner)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
    listOf("kspAndroid", "kspIosArm64", "kspIosSimulatorArm64").forEach { add(it, libs.room.compiler) }
}
