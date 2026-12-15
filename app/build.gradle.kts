
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.google.services)
}

val localProperties = Properties().apply {
    rootProject.file("local.properties")
        .takeIf { it.exists() }
        ?.inputStream()
        ?.use { load(it) }
}
val mapsKey = localProperties.getProperty("MAPS_API_KEY", "")
val apiUrl = localProperties.getProperty("API_BASE_URL", "http://10.0.2.2:8000/").trimEnd('/') + "/"

android {
    namespace = "com.example.ciis2627"

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.ciis2627"
        minSdk = 37
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField(
            "String",
            "ORS_API_KEY",
            "\"${localProperties.getProperty("ORS_API_KEY", "")}\""
        )
        buildConfigField("String", "API_BASE_URL", "\"${apiUrl}\"")
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey

        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile(
                    "proguard-android-optimize.txt"
                ),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Android core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.google.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.fragment)

    // Jetpack Compose
    val composeBom = platform(libs.androidx.compose.bom)

    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)

    // Lifecycle and ViewModel
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)


    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)

    // Maps, turn-by-turn navigation and location
    implementation(libs.maps.compose) {
        // The Navigation SDK ships its own copy of the Maps SDK.
        exclude(group = "com.google.android.gms", module = "play-services-maps")
    }
    implementation(libs.google.navigation)
    implementation(libs.play.services.location)
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

    // Backend API
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Debugging and previews
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
// Starts the local Python backend before debug builds, so it's running when the app opens.
// See backend/dev_server.py. Per-machine settings go in local.properties (never committed):
//   PYTHON=C:\path\to\python.exe   only if "python" isn't found automatically
//   AUTO_START_BACKEND=false        to turn this off (e.g. when using a hosted backend)
val autoStartBackend = localProperties.getProperty("AUTO_START_BACKEND", "true") != "false"
val pythonCommand = localProperties.getProperty("PYTHON")
    ?: if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
val backendDir = rootProject.file("backend")

val startBackend = tasks.register("startBackend") {
    group = "joyrun"
    description = "Starts the local backend if it isn't running yet."
    onlyIf { autoStartBackend }
    doLast {
        try {
            val process = ProcessBuilder(pythonCommand, "dev_server.py")
                .directory(backendDir)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText().trim()
            if (process.waitFor() == 0) logger.lifecycle(output)
            else logger.warn("JoyRun backend did not start:\n$output")
        } catch (e: java.io.IOException) {
            logger.warn("JoyRun backend not started: '$pythonCommand' not found. Set PYTHON=... in local.properties.")
        }
    }
}
tasks.matching { it.name == "preDebugBuild" }.configureEach { dependsOn(startBackend) }