import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// The signing key lives outside the repo; keystore.properties (git-ignored) says where. Without
// that file, release builds come out unsigned and everything else still works.
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

android {
    namespace = "com.dleon86.shotdelta"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.dleon86.shotdelta"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        // OpenCV ships native code for every CPU type; the Pixel only needs 64-bit ARM.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (keystoreProps != null) create("release") {
            storeFile = file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystoreProps != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // The paths are only strings to Gradle; this makes it rerun the tests when a photo changes.
            it.inputs.files(rootProject.fileTree("shots") { include("001/*.jpg", "003/*.jpg", "004/*.jpg") })
                .withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("shots")
            it.systemProperty("shotsDir", rootProject.file("shots/001").absolutePath)
            it.systemProperty("shots003Dir", rootProject.file("shots/003").absolutePath)
            it.systemProperty("shots004Dir", rootProject.file("shots/004").absolutePath)
            it.jvmArgs("--enable-native-access=ALL-UNNAMED")
            it.maxHeapSize = "3g"
        }
    }
    // MigrationTest reads the exported Room schemas as assets. Robolectric only sees the app's own
    // assets, so the debug build carries them (a few KB of JSON; release builds don't).
    sourceSets.getByName("debug").assets.directories.add("$projectDir/schemas")
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":vision"))
    implementation(libs.opencv.android)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.exifinterface)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.room.testing)
    // Desktop OpenCV natives so pipeline tests can run under Robolectric on the PC.
    testImplementation(libs.opencv.jvm)
}
