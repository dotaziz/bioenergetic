plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
    jvm()
    // Keeps commonMain free of JVM-only APIs, so iOS can reuse this module.
    iosArm64()

    sourceSets {
        commonMain.dependencies { api(libs.serialization.json) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
