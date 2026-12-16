import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Image pipeline on the OpenCV Java API. It compiles against desktop OpenCV (openpnp),
// which ships the same org.opencv.* classes as the Android build, so tests run on the PC.
// The app module supplies the Android OpenCV runtime instead.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api(project(":domain"))
    compileOnly(libs.opencv.jvm)
    testImplementation(libs.opencv.jvm)
    testImplementation(libs.junit)
}

tasks.test {
    systemProperty("shotsDir", rootProject.file("shots/001").absolutePath)
    systemProperty("shots002Dir", rootProject.file("shots/002").absolutePath)
    systemProperty("shots003Dir", rootProject.file("shots/003").absolutePath)
    systemProperty("debugDir", layout.buildDirectory.dir("debug").get().asFile.absolutePath)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    maxHeapSize = "3g"
}
