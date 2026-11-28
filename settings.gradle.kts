pluginManagement {
    // OpenWatch's convention plugins (openwatch.android.library and the rest).
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Haven"
// The OpenLink control channel (git submodule at openlink/): OpenVitals is a client of
// OpenWatch through it.
includeBuild("openlink")
// The health formulas OpenVitals and OpenWatch share (git submodule at health-calculations/).
includeBuild("health-calculations")
include(":app")
include(":domain")
// OpenWatch: device families, the watch app and its phone link (merged into Haven).
include(":core:model")
include(":core:fit")
include(":core:devices-api")
include(":core:health-api")
include(":core:health")
include(":core:ui")
include(":core:data")
include(":devices:core")
include(":devices:ble-standard")
include(":devices:ble-standard:protocol")
include(":devices:garmin")
include(":devices:garmin:protocol")
include(":devices:wearos")
include(":devices:xiaomi")
include(":devices:xiaomi:protocol")
include(":feature:healthconnect")
include(":feature:connectedapps")
include(":feature:settings")
include(":feature:home")
include(":feature:device")
include(":feature:watches-wearos")
include(":feature:scales-xiaomi")
include(":feature:watches-garmin")
include(":link-host")
include(":wear")
include(":wear:recording-core")
include(":wearlink")
// OpenWatch's phone shell (device screens), a library inside the Haven app.
include(":watchapp")
