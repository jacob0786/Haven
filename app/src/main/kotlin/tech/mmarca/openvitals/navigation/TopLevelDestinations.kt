package tech.mmarca.openvitals.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Settings
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import java.time.LocalDate
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.features.health.HealthDestination
import tech.mmarca.openvitals.ui.components.OpenVitalsNavigationDestination

/** The four places the bottom bar holds, in order. The first is where Back ends up. */
internal val TopLevelDestinations: List<OpenVitalsNavigationDestination> = listOf(
    OpenVitalsNavigationDestination(
        route = Screen.Dashboard.route,
        labelRes = R.string.bottom_nav_dashboard,
        icon = Icons.Outlined.Dashboard,
    ),
    OpenVitalsNavigationDestination(
        route = Screen.Health.route,
        labelRes = R.string.bottom_nav_health,
        icon = Icons.Outlined.MonitorHeart,
    ),
    OpenVitalsNavigationDestination(
        route = Screen.ManualEntry.route,
        labelRes = R.string.dashboard_action_log,
        icon = Icons.Outlined.AddCircleOutline,
    ),
    OpenVitalsNavigationDestination(
        route = Screen.Settings.route,
        labelRes = R.string.screen_settings,
        icon = Icons.Outlined.Settings,
    ),
)

internal val TopLevelRoutes: Set<String> = TopLevelDestinations.mapTo(mutableSetOf()) { it.route }

/** Moves to a tab. Each keeps its own place, and Back from any of them returns to the summary. */
internal fun NavController.navigateToTopLevel(route: String) {
    navigate(route) {
        popUpTo(Screen.Dashboard.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Tabs sit side by side, so going between them is not going deeper and does not slide. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.isBetweenTabs(): Boolean =
    initialState.destination.route in TopLevelRoutes && targetState.destination.route in TopLevelRoutes

/** The route behind a row of the Health page. The page has no day of its own, so it opens on today. */
internal fun healthDestinationRoute(destination: HealthDestination): String {
    val today = LocalDate.now()
    return when (destination) {
        is HealthDestination.Metric -> dashboardTileDestination(destination.id, today)
        HealthDestination.Stress -> Screen.StressDetails.createRoute(today.toString())
        HealthDestination.TrainingReadiness -> Screen.TrainingReadinessDetails.createRoute(today.toString())
        HealthDestination.HeartRateRecovery -> HeartRecoveryDetailRoute
        HealthDestination.Achievements -> Screen.Achievements.route
    }
}
