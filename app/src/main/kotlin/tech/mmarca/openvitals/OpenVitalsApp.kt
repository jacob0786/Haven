package tech.mmarca.openvitals

import android.app.Application
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import tech.mmarca.openvitals.core.diagnostics.CrashReportHandler
import tech.mmarca.openvitals.core.diagnostics.CrashReportStore
import tech.mmarca.openvitals.core.performance.AppForegroundGate
import tech.mmarca.openvitals.data.migration.FlutterDataMigrator
import tech.mmarca.openvitals.data.migration.FlutterMigrationEntryPoint
import tech.mmarca.openvitals.data.repository.PreferencesRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.concurrent.thread

@HiltAndroidApp
class OpenVitalsApp : Application(), androidx.work.Configuration.Provider {

    // Needed before the first screen: the language, and whether the app is in the foreground.
    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var appForegroundGate: AppForegroundGate

    // Lazy, so Hilt does not build their graph inside super.onCreate(). See AppStartupActors.
    @Inject lateinit var startupActors: dagger.Lazy<AppStartupActors>

    override fun onCreate() {
        if (BuildConfig.DEBUG) logMainThreadStalls()
        // The Flutter migration splits around super.onCreate(): preference writes
        // must land before Hilt constructs PreferencesRepository, and the database
        // import needs the Hilt-provided Room. See FlutterDataMigrator.
        val flutterMigrator = FlutterDataMigrator(this)
        val flutterMigrationPending = flutterMigrator.migrateIfNeeded()
        super.onCreate()
        if (flutterMigrationPending) {
            flutterMigrator.importDatabaseAndFinish(
                EntryPointAccessors
                    .fromApplication(this, FlutterMigrationEntryPoint::class.java)
                    .openVitalsDatabase(),
            )
        }
        CrashReportHandler.install(this)
        AppCompatDelegate.setApplicationLocales(preferencesRepository.appLanguage.toLocaleListCompat())
        appForegroundGate.registerProcessLifecycle(ProcessLifecycleOwner.get())
        // Haven: the screenshot setting applies to every screen, the device screens included.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) = app.haven.health.HavenPrefs.applyScreenshotPolicy(a)
            override fun onActivityResumed(a: android.app.Activity) = app.haven.health.HavenPrefs.applyScreenshotPolicy(a)
            override fun onActivityStarted(a: android.app.Activity) = Unit
            override fun onActivityPaused(a: android.app.Activity) = Unit
            override fun onActivityStopped(a: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) = Unit
            override fun onActivityDestroyed(a: android.app.Activity) = Unit
        })
        // Haven: start the device side (OpenWatch's watch link, sync and device families).
        tech.mmarca.openwatch.OpenWatchStartup.start(this)
        thread(name = "app-startup") {
            CrashReportStore.pruneStale(this)
            startupActors.get().start { observer ->
                // A late observer is brought up to the current state, so no start is missed.
                mainHandler.post { ProcessLifecycleOwner.get().lifecycle.addObserver(observer) }
            }
        }
        started.countDown()
    }

    // Haven: WorkManager is normally started by androidx.startup before onCreate; offering the
    // configuration here as well means it can never be used uninitialised (on-demand init).
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    companion object {
        private val started = CountDownLatch(1)

        /**
         * Waits for [onCreate] to finish. A content provider call can arrive on a
         * binder thread before that, while the Flutter migration still runs.
         */
        fun awaitStarted(timeoutMillis: Long): Boolean = started.await(timeoutMillis, TimeUnit.MILLISECONDS)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Locale and regional-preference changes arrive here first.
        preferencesRepository.refreshSystemUnitSystem()
    }
}

// Debug builds only: log disk reads, disk writes and flagged slow calls on the main thread.
// Never crashes the app.
private fun logMainThreadStalls() {
    StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .detectDiskWrites()
            .detectCustomSlowCalls()
            .penaltyLog()
            .build(),
    )
}
