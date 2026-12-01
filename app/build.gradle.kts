import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProperties = Properties().apply {
    val local = rootProject.file("local.properties")
    if (local.exists()) local.inputStream().use(::load)
}
val mapsKey = localProperties.getProperty("MAPS_API_KEY", "")
val apiUrl = localProperties.getProperty("API_BASE_URL", "http://10.0.2.2:8000/").trimEnd('/') + "/"

android {
    namespace = "com.example.ciis2627"
    compileSdk = 36 // Intentionally stays on the AGP 8.13 + Gradle 8.13 toolchain.

    defaultConfig {
        applicationId = "com.example.ciis2627"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        buildConfigField("String", "API_BASE_URL", "\"${apiUrl}\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

dependencies {
    dependencies {

        constraints {
            implementation("androidx.core:core") {
                version {
                    strictly("1.17.0")
                }
            }

            implementation("androidx.core:core-ktx") {
                version {
                    strictly("1.17.0")
                }
            }
        }

        // Keep all your existing dependencies here
    }
    // Retain original XML resources and dependencies for team integration.
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    // These coordinated versions target AGP 8.13 / compileSdk 36, avoiding the
    // Compose 1.12+ requirement for AGP 9 / compileSdk 37.
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.fragment:fragment:1.8.9")
    implementation("com.google.maps.android:maps-compose:6.12.2") {
        exclude(group = "com.google.android.gms", module = "play-services-maps")
    }
    implementation("com.google.android.libraries.navigation:navigation:8.1.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation("com.google.android.gms:play-services-location:21.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
