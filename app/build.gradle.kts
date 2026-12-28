import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.umair.storeroom"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.umair.storeroom"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where the app sends count lines. 10.0.2.2 is the computer running the
        // emulator; for a phone, build with -PsyncUrl=http://<computer's IP>:8080
        val syncUrl = (project.findProperty("syncUrl") as String?) ?: "http://10.0.2.2:8080"
        buildConfigField("String", "SYNC_BASE_URL", "\"$syncUrl\"")
    }

    buildTypes {
        // A release build that can be installed next to nothing else and
        // profiled: same code as release, signed with the debug key, and
        // marked profileable in src/benchmark/AndroidManifest.xml.
        // Measure speed with this, never with debug (see README, Performance).
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    // On-device tests run against debug unless -PtestBuildType=benchmark,
    // which is how the long sample list is loaded into a benchmark build.
    testBuildType = (project.findProperty("testBuildType") as String?) ?: "debug"

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // Robolectric tests read the real sample_items.csv from assets.
        unitTests.isIncludeAndroidResources = true
    }

    // The migration test reads the exported Room schemas. Robolectric takes
    // assets from the debug build, so they go there (debug builds only).
    sourceSets["debug"].assets.srcDir("$projectDir/schemas")
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

ksp {
    // Every schema version is written to app/schemas/ and committed, so
    // schema changes show up in review and migrations can be tested.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)

    // Barcode scanning: CameraX for the camera, ML Kit (bundled model, so it
    // works offline from the first start) for decoding. See docs/adr/0002.
    implementation(libs.camera.camera2)
    implementation(libs.camera.view)
    implementation(libs.camera.mlkit.vision)
    implementation(libs.mlkit.barcode.scanning)

    // Background sync that waits for a network and retries on failure.
    implementation(libs.work.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.room.testing)
    testImplementation(libs.work.testing)
    testImplementation(libs.mockwebserver)
    debugImplementation(libs.compose.ui.test.manifest)

    // On-device check that the scanner decodes a printed shelf label.
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.zxing.core)
}
