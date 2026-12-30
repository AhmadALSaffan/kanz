import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":app:shared"))

    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.biometric) // brings FragmentActivity
    implementation(libs.koin.android)
}

android {
    namespace = "com.kanz"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "com.kanz"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

/** From -Pkanz.url=..., or from local.properties, which stays out of Git. */
val localUrl = providers.fileContents(rootProject.layout.projectDirectory.file("local.properties")).asText.map { text -> text.lineSequence().firstOrNull { it.startsWith("kanz.url=") }?.substringAfter('=')?.trim().orEmpty() }
// A release build without a secure server address would not work, so it stops here.
val serverUrl = providers.gradleProperty("kanz.url").orElse(localUrl).orElse("")
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    val url = serverUrl
    doLast { check(url.get().startsWith("https://")) { "Release builds need -Pkanz.url=https://..." } }
}
