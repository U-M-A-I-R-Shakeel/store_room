import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// -PsyncUrl=... : the sync server address (see defaultConfig and release below).
val syncUrl = project.findProperty("syncUrl") as String?

android {
    namespace = "com.umair.storeroom"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.umair.storeroom"
        minSdk = 24
        targetSdk = 36
        versionCode = 6
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where debug builds send count lines: the mock server on the computer
        // running the emulator (10.0.2.2). For a phone on the same Wi-Fi, build
        // with -PsyncUrl=http://<computer's IP>:8080
        buildConfigField("String", "SYNC_BASE_URL", "\"${syncUrl ?: "http://10.0.2.2:8080"}\"")
    }

    // The release signing key lives outside the repository. keystore.properties
    // (see keystore.properties.example and docs/HANDOVER.md) says where it is.
    // Without it, release builds are left unsigned and tools/build_release.sh stops.
    val keystoreFile = rootProject.file(
        System.getenv("STOREROOM_KEYSTORE_PROPERTIES") ?: "keystore.properties",
    )
    if (keystoreFile.exists()) {
        val keys = Properties().apply { keystoreFile.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = rootProject.file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    buildTypes {
        getByName("release") {
            // R8 removes unused code and resources: a smaller APK that is
            // harder to pick apart. Libraries ship their own keep rules.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            // Release builds only talk to an HTTPS server, and only when one is
            // given with -PsyncUrl=https://... Without one, sync is off: counts
            // stay on the phone and leave it as CSV reports. See docs/HANDOVER.md.
            buildConfigField("String", "SYNC_BASE_URL", "\"${syncUrl.orEmpty()}\"")
        }
        // A release build that can be profiled: signed with the debug key and
        // marked profileable in src/benchmark/AndroidManifest.xml. It keeps the
        // setup the README's Performance numbers were measured with (no R8, the
        // emulator's mock server address). Never measure speed with debug.
        create("benchmark") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("String", "SYNC_BASE_URL", "\"${syncUrl ?: "http://10.0.2.2:8080"}\"")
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

// Checked only when a release is built, so debug builds can still use the
// plain-HTTP mock server with -PsyncUrl=http://...
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        val url = syncUrl.orEmpty()
        require(url.isEmpty() || url.startsWith("https://")) {
            "Release builds need an https:// sync server, or none (got -PsyncUrl=$url)"
        }
    }
}
