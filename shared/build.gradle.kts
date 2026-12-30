plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(17)
    jvm()
    android {
        namespace = "app.bioenergetic.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
        // For the font.
        androidResources { enable = true }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(libs.mp.runtime)
            api(libs.mp.foundation)
            api(libs.mp.ui)
            api(libs.mp.material3)
            implementation(libs.mp.lifecycle)
            api(libs.datastore)
        }
        androidMain.dependencies {
            implementation(libs.activity.compose)
            implementation(libs.asset.delivery)
        }
        // One copy of the font serves both.
        jvmMain { resources.srcDir("src/androidMain/res") }
    }
}
