plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(17) }

application {
    mainClass = "app.bioenergetic.studio.MainKt"
    applicationDefaultJvmArgs = listOf("-Xmx512m", "-Djava.awt.headless=true")
}

dependencies { implementation(project(":core")) }
