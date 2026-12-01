import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlinSerialization)
}

// local.properties is git-ignored, so each developer keeps their own Maps API key there.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// A missing, blank or still-copied-from-the-example key means "no key": routing falls back to mock data.
val mapsApiKey = localProperties.getProperty("MAPS_API_KEY", "").trim()
val hasMapsKey = mapsApiKey.isNotEmpty() && !mapsApiKey.startsWith("<")

// Room writes a JSON schema per database version here; commit them so migrations can be written
// against them. The Room plugin also adds them to androidTest assets for MigrationTestHelper.
room {
    schemaDirectory("$projectDir/schemas")
}

android {
    namespace = "ie.hushpath.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ie.hushpath.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Without a key (e.g. on CI) the app still builds; the map just won't load.
        manifestPlaceholders["MAPS_API_KEY"] = if (hasMapsKey) mapsApiKey else "MISSING_KEY"

        // The same key is used for routing requests; it is empty when there is no real key.
        buildConfigField("String", "MAPS_API_KEY", "\"${if (hasMapsKey) mapsApiKey else ""}\"")

        // The backend address. The default needs `adb reverse tcp:8080 tcp:8080` (emulator or USB phone), because
        // Android 17 blocks apps from local-network addresses like 10.0.2.2. Set API_BASE_URL to an https server instead.
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"${localProperties.getProperty("API_BASE_URL", "http://localhost:8080")}\""
        )
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }
    sourceSets {
        getByName("debug") {
            manifest.srcFile("src/main/AndroidManifest.xml")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.room.testing)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.maps.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}