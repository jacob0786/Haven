// OpenWatch's phone shell (its device screens, navigation and Hilt bindings), merged into Haven
// as a library. The Haven app (:app) owns the Application class, the launcher and the signing.
plugins {
    id("openwatch.android.library")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "tech.mmarca.openwatch"
    defaultConfig {
        minSdk = 26
        buildConfigField("boolean", "OPENWATCH_DIAGNOSTICS", "false")
        buildConfigField("String", "VERSION_NAME", "\"" + providers.gradleProperty("haven.versionName").getOrElse("2.0.0") + "\"")
        buildConfigField("int", "VERSION_CODE", providers.gradleProperty("haven.versionCode").getOrElse("200"))
    }
    buildTypes {
        debug { buildConfigField("boolean", "OPENWATCH_DIAGNOSTICS", "true") }
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    lint { disable += setOf("MissingTranslation") }
}

dependencies {
    // The OpenLink host: what OpenWatch offers through it, with the library (the openlink/
    // submodule, a composite build) as its api; the trust store and the binder are built in
    // di/LinkModule.
    implementation(project(":link-host"))
    // The Garmin watches' screens, bound into the device screen's contributions.
    implementation(project(":feature:watches-garmin"))
    // The S400 scale's screens, bound into the device screen's contributions.
    implementation(project(":feature:scales-xiaomi"))
    // The Wear OS watch's screens, bound into the device screen's contributions.
    implementation(project(":feature:watches-wearos"))
    // The screens every device family shares, and the contributions a family's screens plug in through.
    implementation(project(":feature:device"))
    // Home's frame; the app's HomeRoute fills its sections.
    implementation(project(":feature:home"))
    // Settings and the body profile.
    implementation(project(":feature:settings"))
    // The apps that use OpenWatch over OpenLink.
    implementation(project(":feature:connectedapps"))
    // The Health Connect setup screen and the health data list.
    implementation(project(":feature:healthconnect"))
    // The pure models, which also bring health-calculations, and the FIT codec.
    implementation(project(":core:model"))
    implementation(project(":core:fit"))
    // The device contracts: families, features, the sync port, pairing, presence.
    implementation(project(":core:devices-api"))
    // The devices' Health Connect contracts: the record sink, its write helpers, the strict reads.
    implementation(project(":core:health-api"))
    // Health Connect as the app reaches it: the gateway, the record sink, the activity writes, the catalog.
    implementation(project(":core:health"))
    // The theme, the shared components, the formatters and ScreenError, the OS permission checks.
    implementation(project(":core:ui"))
    // Room, the registry, the per-device state and the preferences. The database is built here
    // (di/AppModule); a family's own table contract is implemented here over its DAO.
    implementation(project(":core:data"))
    // What every device family shares on Android: the radio lease, the GATT link and the BLE
    // scanner, companion pairing, the sync controller and its schedule.
    implementation(project(":devices:core"))
    // The Garmin watches, which bind themselves (GarminModule); the protocol comes with them.
    implementation(project(":devices:garmin"))
    // The Wear OS watch's phone side, which binds itself (WearOsModule).
    implementation(project(":devices:wearos"))
    // The Xiaomi S400 scale, which binds itself (XiaomiScaleModule); its codec comes with it.
    implementation(project(":devices:xiaomi"))
    // The devices of the Bluetooth standard health profiles, which bind themselves (BleStandardModule).
    implementation(project(":devices:ble-standard"))
    implementation(project(":wearlink"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)

    // Compose
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    // Instrumentation runs against the `ci` variant, not `debug`. ui-test-manifest
    // is what declares the ComponentActivity that createComposeRule launches into,
    // so without it on this variant every Compose test fails identically at
    // startup with "Unable to resolve activity for MAIN/LAUNCHER" — before any
    // assertion runs, and regardless of what the test does.

    // Activity + Navigation
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)

    // Lifecycle + ViewModel
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Background work
    implementation(libs.androidx.work.runtime.ktx)

    // The database is built here; its entities, DAOs and migrations are :core:data's.
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)

    // Health Connect
    implementation(libs.health.connect.client)

    // Dependency injection
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)

    // Testing
    // The app's own tests: the architecture tests, the Hilt graph, the routes, the add-a-watch
    // flow over both watch families' pairings, the tables a family's contract is joined to.
    // Every screen's and module's other tests live with their code.
    // The shared fakes of the device contracts: a sync port, a pairing, a family.
    // The FIT test bytes the FIT codec's tests build their files with.
    // SharedPreferences in memory and a SecretSeal on a software key, shared with the device modules.
    // The main dispatcher swapped for the tests' (MainDispatcherRule).
    // routeHandle(): the SavedStateHandle Navigation gives a route.
    // The registry and the body profile in memory.
    // Real org.json for local tests (the android.jar copy is a throwing stub).
    // The Hilt graph test builds the real graph on the JVM.
}
