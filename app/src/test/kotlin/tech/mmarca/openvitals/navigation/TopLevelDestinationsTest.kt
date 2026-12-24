package tech.mmarca.openvitals.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TopLevelDestinationsTest {

    @Test
    fun `the bar starts on the summary, where Back from any tab ends`() {
        assertEquals(Screen.Dashboard.route, TopLevelDestinations.first().route)
    }

    @Test
    fun `every tab is a screen with a plain route`() {
        // The bar matches the live route exactly, so a tab with an argument would never show as selected.
        val screens = Screen.all.associateBy { it.route }

        TopLevelDestinations.forEach { tab ->
            assertTrue("${tab.route} is not a screen", tab.route in screens)
            assertEquals(tab.route, screens.getValue(tab.route).basePath)
            assertTrue("${tab.route} takes an argument", '{' !in tab.route)
        }
    }
}
