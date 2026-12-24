package tech.mmarca.openvitals.features.health

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.features.dashboard.DashboardWidgetId
import tech.mmarca.openvitals.features.dashboard.dashboardWidgetMeta
import tech.mmarca.openvitals.features.dashboard.dashboardWidgetTitleRes
import tech.mmarca.openvitals.ui.theme.HeartColor
import tech.mmarca.openvitals.ui.theme.VitalsColor
import tech.mmarca.openvitals.ui.theme.WorkoutColor

/** Where a row of the Health page leads. */
internal sealed interface HealthDestination {
    data class Metric(val id: DashboardWidgetId) : HealthDestination
    data object Stress : HealthDestination
    data object TrainingReadiness : HealthDestination
    data object HeartRateRecovery : HealthDestination
    data object Achievements : HealthDestination
}

/** The page's sections, in reading order. The last one has no heading: its rows are records, not metrics. */
internal enum class HealthCategory(@param:StringRes val titleRes: Int?) {
    ACTIVITY(R.string.data_sharing_group_activity_title),
    SLEEP_AND_RECOVERY(R.string.data_sharing_group_recovery_title),
    HEART(R.string.data_sharing_group_heart_title),
    VITALS(R.string.data_sharing_group_vitals_title),
    NUTRITION(R.string.data_sharing_group_nutrition_title),
    BODY(R.string.data_sharing_group_body_title),
    RECORDS(null),
}

internal data class HealthDirectoryEntry(
    val destination: HealthDestination,
    @param:StringRes val titleRes: Int,
    val icon: ImageVector,
    /** Null for a row that is not a metric: accents are for data. */
    val accentColor: Color?,
)

/**
 * Every metric the app has, by category, whether or not the summary shows it. A tile removed from
 * the summary used to leave its metric with no way in.
 */
internal val HealthDirectory: Map<HealthCategory, List<HealthDirectoryEntry>> =
    HealthCategory.entries.associateWith { category ->
        DashboardWidgetId.entries.filter { it.healthCategory() == category }.map(::metricEntry) +
            category.extraEntries()
    }

/** Null for the two ids that are not a metric of their own: the watch, and the weekly view of cardio load. */
internal fun DashboardWidgetId.healthCategory(): HealthCategory? = when (this) {
    DashboardWidgetId.STEPS,
    DashboardWidgetId.DISTANCE,
    DashboardWidgetId.CALORIES_OUT,
    DashboardWidgetId.ACTIVE_CALORIES,
    DashboardWidgetId.FLOORS,
    DashboardWidgetId.ELEVATION,
    DashboardWidgetId.WHEELCHAIR_PUSHES,
    DashboardWidgetId.WORKOUT,
    DashboardWidgetId.CARDIO_LOAD,
    -> HealthCategory.ACTIVITY
    DashboardWidgetId.SLEEP,
    DashboardWidgetId.BODY_ENERGY,
    DashboardWidgetId.MINDFULNESS,
    -> HealthCategory.SLEEP_AND_RECOVERY
    DashboardWidgetId.AVG_HEART_RATE,
    DashboardWidgetId.RESTING_HEART_RATE,
    DashboardWidgetId.HRV,
    DashboardWidgetId.VO2_MAX,
    -> HealthCategory.HEART
    DashboardWidgetId.BLOOD_PRESSURE,
    DashboardWidgetId.SPO2,
    DashboardWidgetId.RESPIRATORY_RATE,
    DashboardWidgetId.BODY_TEMPERATURE,
    DashboardWidgetId.BLOOD_GLUCOSE,
    DashboardWidgetId.SKIN_TEMPERATURE,
    -> HealthCategory.VITALS
    DashboardWidgetId.HYDRATION,
    DashboardWidgetId.CALORIES_IN,
    DashboardWidgetId.PROTEIN,
    DashboardWidgetId.CARBS,
    DashboardWidgetId.FAT,
    DashboardWidgetId.CAFFEINE,
    -> HealthCategory.NUTRITION
    DashboardWidgetId.WEIGHT,
    DashboardWidgetId.HEIGHT,
    DashboardWidgetId.BMI,
    DashboardWidgetId.FFMI,
    DashboardWidgetId.BODY_FAT,
    DashboardWidgetId.LEAN_MASS,
    DashboardWidgetId.BMR,
    DashboardWidgetId.BONE_MASS,
    DashboardWidgetId.BODY_WATER_MASS,
    DashboardWidgetId.CYCLE,
    -> HealthCategory.BODY
    DashboardWidgetId.MEDICAL_RECORDS -> HealthCategory.RECORDS
    DashboardWidgetId.WEEKLY_CARDIO_LOAD,
    DashboardWidgetId.OPENWATCH,
    -> null
}

private fun metricEntry(id: DashboardWidgetId): HealthDirectoryEntry {
    val meta = dashboardWidgetMeta(id)
    return HealthDirectoryEntry(
        destination = HealthDestination.Metric(id),
        // The tile's name, but for the few that name one day's reading rather than the metric.
        titleRes = when (id) {
            DashboardWidgetId.WORKOUT -> R.string.screen_activities
            DashboardWidgetId.CARDIO_LOAD -> R.string.metric_cardio_load
            DashboardWidgetId.WEIGHT -> R.string.metric_weight
            DashboardWidgetId.AVG_HEART_RATE -> R.string.metric_average_heart_rate
            else -> dashboardWidgetTitleRes(id)
        },
        icon = meta.icon,
        accentColor = meta.accentColor,
    )
}

private fun HealthCategory.extraEntries(): List<HealthDirectoryEntry> = when (this) {
    HealthCategory.SLEEP_AND_RECOVERY -> listOf(
        HealthDirectoryEntry(
            HealthDestination.TrainingReadiness,
            R.string.screen_training_readiness,
            Icons.Outlined.FitnessCenter,
            WorkoutColor,
        ),
        HealthDirectoryEntry(
            HealthDestination.Stress,
            R.string.screen_stress_tracking,
            Icons.Outlined.Speed,
            VitalsColor,
        ),
    )
    HealthCategory.HEART -> listOf(
        HealthDirectoryEntry(
            HealthDestination.HeartRateRecovery,
            R.string.heart_rate_recovery_history_title,
            Icons.Outlined.MonitorHeart,
            HeartColor,
        ),
    )
    HealthCategory.RECORDS -> listOf(
        HealthDirectoryEntry(
            HealthDestination.Achievements,
            R.string.screen_achievements,
            Icons.Outlined.WorkspacePremium,
            accentColor = null,
        ),
    )
    else -> emptyList()
}
