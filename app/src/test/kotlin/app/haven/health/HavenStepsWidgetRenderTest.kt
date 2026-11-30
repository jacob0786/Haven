package app.haven.health

import android.os.Parcel
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import app.haven.health.widget.HavenStepsWidget
import app.haven.health.widget.StepsSnapshot
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tech.mmarca.openvitals.OpenVitalsApp

/**
 * Renders the steps widget to the RemoteViews a launcher receives, at sizes from a 1x1 ring
 * to a large 4x3 tile, with and without data and with the goal met. Each must translate
 * without error and stay far below Android's 1 MB widget-update limit.
 */
@OptIn(ExperimentalGlanceApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = OpenVitalsApp::class)
class HavenStepsWidgetRenderTest {
    private val sizes = listOf(
        DpSize(57.dp, 57.dp),    // 1x1
        DpSize(120.dp, 57.dp),   // 2x1
        DpSize(200.dp, 90.dp),   // 3x1
        DpSize(330.dp, 100.dp),  // 4x1 wide (mini week)
        DpSize(180.dp, 200.dp),  // 2x2 narrow-tall
        DpSize(330.dp, 180.dp),  // 4x2 (Samsung-style)
        DpSize(420.dp, 300.dp),  // big
    )

    private fun state(today: Long, goal: Int): Any {
        val p = mutablePreferencesOf()
        StepsSnapshot.write(
            p,
            StepsSnapshot(LocalDate.now(), today, goal, listOf(6200L, null, 9100L, 4300L, 12000L, 7800L, today)),
        )
        return p
    }

    private fun render(size: DpSize, state: Any?): Int = runBlocking {
        val rv = HavenStepsWidget().compose(ApplicationProvider.getApplicationContext(), size = size, state = state)
        val parcel = Parcel.obtain()
        try {
            rv.writeToParcel(parcel, 0)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    @Test fun rendersAtEverySizeUnderGoal() = sizes.forEach { s ->
        val bytes = render(s, state(5432, 8000))
        assertTrue("$s is $bytes bytes", bytes in 1..400_000)
    }

    @Test fun rendersAtEverySizeGoalMet() = sizes.forEach { s ->
        val bytes = render(s, state(12_345, 8000))
        assertTrue("$s is $bytes bytes", bytes in 1..400_000)
    }

    @Test fun rendersBeforeFirstLoad() = sizes.forEach { s ->
        assertTrue(render(s, mutablePreferencesOf()) > 0)
    }

    @Test fun oldSnapshotRollsForward() {
        val p = mutablePreferencesOf()
        StepsSnapshot.write(p, StepsSnapshot(LocalDate.now().minusDays(2), 9000, 8000, List(7) { 1000L * (it + 1) }))
        val s = StepsSnapshot.from(p)!!
        assertTrue(s.day == LocalDate.now() && s.today == 0L && s.week.size == 7 && s.week.last() == null && s.week[4] == 7000L)
    }
}
