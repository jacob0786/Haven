package app.haven.health

import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tech.mmarca.openvitals.OpenVitalsApp

/**
 * Boots the real merged Application (OpenVitals' dashboard + OpenWatch's device side, one Hilt
 * graph) and opens the dashboard and the Devices screen. Fails on any crash, including one on a
 * background start-up thread.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = OpenVitalsApp::class)
class HavenStartupSmokeTest {
    private val crashes = Collections.synchronizedList(mutableListOf<Throwable>())
    private var previous: Thread.UncaughtExceptionHandler? = null

    @Before fun watchThreads() {
        previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> crashes += IllegalStateException("crash on ${t.name}", e) }
    }

    @After fun restore() {
        Thread.setDefaultUncaughtExceptionHandler(previous)
    }

    private fun settle() {
        repeat(30) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(100)
        }
    }

    @Test fun applicationStartsWithBothHalves() {
        val app = ApplicationProvider.getApplicationContext<OpenVitalsApp>()
        assertEquals("app.haven.health", app.packageName.removeSuffix(".ci"))
        settle()
        assertTrue("start-up crashed: ${crashes.firstOrNull()?.stackTraceToString()}", crashes.isEmpty())
    }

    @Test fun dashboardOpens() {
        ActivityScenario.launch(tech.mmarca.openvitals.MainActivity::class.java).use { s ->
            settle()
            assertEquals(Lifecycle.State.RESUMED, s.state)
        }
        assertTrue("crashed: ${crashes.firstOrNull()?.stackTraceToString()}", crashes.isEmpty())
    }

    @Test fun devicesScreenOpens() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), tech.mmarca.openwatch.MainActivity::class.java)
        ActivityScenario.launch<tech.mmarca.openwatch.MainActivity>(intent).use { s ->
            settle()
            assertEquals(Lifecycle.State.RESUMED, s.state)
        }
        assertTrue("crashed: ${crashes.firstOrNull()?.stackTraceToString()}", crashes.isEmpty())
    }

    @Test fun screenshotSettingDefaultsToAllowed() {
        val app = ApplicationProvider.getApplicationContext<OpenVitalsApp>()
        assertEquals(false, HavenPrefs.blockScreenshots(app))
        ActivityScenario.launch(tech.mmarca.openvitals.MainActivity::class.java).use { s ->
            s.onActivity { a ->
                val secure = a.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE
                assertEquals(0, secure)
            }
            HavenPrefs.setBlockScreenshots(app, true)
            s.recreate()
            s.onActivity { a ->
                val secure = a.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE
                assertTrue("block screenshots should set FLAG_SECURE", secure != 0)
            }
        }
        HavenPrefs.setBlockScreenshots(app, false)
    }
}
