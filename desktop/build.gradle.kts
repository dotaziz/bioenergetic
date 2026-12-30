import java.time.Duration
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.swing)
    implementation(libs.concentus)
    implementation(libs.desktop.filament.gltfio)
    implementation(libs.desktop.filament.utils)
    implementation(libs.mp.lifecycle)
    testImplementation(kotlin("test"))
    testImplementation(libs.mp.ui.test)
}

/** The exercise files and both voices, laid out the way the installed app finds them. */
val bundle by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("bundle"))
    into("common/content") { from(rootProject.file("content")) }
    into("common/voice-gentle") { from(rootProject.file("voice-gentle/src/main/assets")) }
}

compose.desktop.application {
    mainClass = "app.bioenergetic.desktop.MainKt"
    // The Java that runs Gradle may be one without windows.
    javaHome = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }.get().metadata.installationPath.asFile.path
    // Shrinking would need rules for everything native code looks up by name.
    buildTypes.release.proguard.isEnabled = false
    nativeDistributions {
        targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
        packageName = "Bioenergetic"
        packageVersion = "0.1.0"
        // Mac installers do not accept versions below 1.
        macOS { packageVersion = "1.0.0"; bundleID = "app.bioenergetic"; iconFile = file("icons/icon.icns") }
        windows {
            iconFile = file("icons/icon.ico")
            menu = true
            shortcut = true
            perUserInstall = true
            // Lets a newer installer replace an older one, so it must never change.
            upgradeUuid = "0d14807d-5bd3-4d54-9697-159dc24928be"
        }
        linux { iconFile = file("icons/icon.png") }
        // DataStore reaches for sun.misc.Unsafe.
        modules("jdk.unsupported")
        appResourcesRootDir = layout.dir(bundle.map { it.destinationDir })
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(bundle) }

// While developing, files are read straight from the project, so an edit shows at the next start.
tasks.withType<JavaExec>().configureEach { systemProperty("bioenergetic.project", rootDir.path) }
tasks.test {
    // The whole run takes seconds. A hang has to fail, not hold up the build.
    timeout = Duration.ofMinutes(2)
    systemProperty("bioenergetic.project", rootDir.path)
    systemProperty("java.awt.headless", "true")
    systemProperty("content", rootProject.file("content").path)
}

/** Opens the real window for a few seconds and keeps a picture of it: `./gradlew :desktop:shot -Pto=/some/today.png`. */
tasks.register<JavaExec>("shot") {
    mainClass = "app.bioenergetic.desktop.ShotKt"
    classpath = sourceSets.test.get().runtimeClasspath
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(17) }
    args(providers.gradleProperty("to").getOrElse(layout.buildDirectory.file("shot.png").get().asFile.path))
}
