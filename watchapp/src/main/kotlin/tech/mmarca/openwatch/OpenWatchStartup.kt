package tech.mmarca.openwatch

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.concurrent.thread
import tech.mmarca.openwatch.core.performance.AppForegroundGate

/**
 * What OpenWatch's own Application class used to do, now run by Haven's Application
 * (OpenVitalsApp) after its super.onCreate(): the foreground gate and the device start-up actors.
 */
object OpenWatchStartup {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun appForegroundGate(): AppForegroundGate
        fun startupActors(): dagger.Lazy<AppStartupActors>
    }

    fun start(app: Application) {
        val deps = EntryPointAccessors.fromApplication(app, Deps::class.java)
        deps.appForegroundGate().registerProcessLifecycle(ProcessLifecycleOwner.get())
        val actors = deps.startupActors()
        thread(name = "openwatch-startup") { actors.get().start() }
    }
}
