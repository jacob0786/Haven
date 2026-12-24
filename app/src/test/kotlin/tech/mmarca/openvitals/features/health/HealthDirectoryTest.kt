package tech.mmarca.openvitals.features.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.features.dashboard.DashboardWidgetId

/** The Health page is the way to a metric the summary does not show, so none may be missing from it. */
class HealthDirectoryTest {

    private val listedMetrics = HealthDirectory.values.flatten()
        .mapNotNull { (it.destination as? HealthDestination.Metric)?.id }

    @Test
    fun `every metric is listed once`() {
        // The watch is a device, and weekly cardio opens the same screen as cardio load.
        val notMetrics = setOf(DashboardWidgetId.OPENWATCH, DashboardWidgetId.WEEKLY_CARDIO_LOAD)

        assertEquals(DashboardWidgetId.entries.toSet() - notMetrics, listedMetrics.toSet())
        assertEquals("a metric is listed twice", listedMetrics.size, listedMetrics.toSet().size)
    }

    @Test
    fun `no two rows of a section share a name`() {
        HealthDirectory.forEach { (category, entries) ->
            assertTrue("$category is empty", entries.isNotEmpty())
            assertEquals("$category repeats a name", entries.size, entries.map { it.titleRes }.toSet().size)
        }
    }
}
