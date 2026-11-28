// Haven: pin the Kotlin compiler that AGP's built-in Kotlin uses in this included build to the
// same 2.4.20 as the rest of Haven, so every openlink module emits the same metadata version.
buildscript {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}

plugins {
    alias(libs.plugins.android.library) apply false
}

allprojects {
    group = "tech.mmarca.openlink"
    version = providers.gradleProperty("openlink.version").orElse("0.1.0-SNAPSHOT").get()
}

// The whole gate in one invocation: unit tests and lint of the three libraries.
tasks.register("verifyCi") {
    group = "verification"
    description = "Runs the unit tests and lint of every module."
    dependsOn(
        ":contract:testDebugUnitTest", ":host:testDebugUnitTest", ":client:testDebugUnitTest",
        ":contract:lintDebug", ":host:lintDebug", ":client:lintDebug",
    )
}
