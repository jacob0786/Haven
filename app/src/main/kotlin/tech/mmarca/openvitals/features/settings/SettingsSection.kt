package tech.mmarca.openvitals.features.settings

import androidx.annotation.StringRes
import tech.mmarca.openvitals.R

enum class SettingsSection(
    @param:StringRes val titleRes: Int,
    @param:StringRes val summaryRes: Int,
) {
    HAVEN(
        titleRes = R.string.settings_haven_group_title,
        summaryRes = R.string.settings_haven_group_body,
    ),
    DISPLAY(
        titleRes = R.string.settings_display_group_title,
        summaryRes = R.string.settings_display_group_summary,
    ),
    ACTIVITIES(
        titleRes = R.string.settings_activities_group_title,
        summaryRes = R.string.settings_activities_group_summary,
    ),
    SENSORS(
        titleRes = R.string.settings_sensors_group_title,
        summaryRes = R.string.settings_sensors_group_body,
    ),

    NUTRITION(
        titleRes = R.string.settings_nutrition_group_title,
        summaryRes = R.string.settings_nutrition_group_body,
    ),
    BODY_PROFILE(
        titleRes = R.string.settings_body_profile_group_title,
        summaryRes = R.string.settings_body_profile_group_body,
    ),
    VITALS(
        titleRes = R.string.settings_vitals_group_title,
        summaryRes = R.string.settings_vitals_group_body,
    ),
    RECOVERY(
        titleRes = R.string.settings_recovery_group_title,
        summaryRes = R.string.settings_recovery_group_body,
    ),
    CYCLE(
        titleRes = R.string.settings_cycle_group_title,
        summaryRes = R.string.settings_cycle_group_body,
    ),
    DATA_IMPORT(
        titleRes = R.string.settings_data_transfer_group_title,
        summaryRes = R.string.settings_data_transfer_group_body,
    ),
    OPENWATCH(
        titleRes = R.string.settings_openwatch_group_title,
        summaryRes = R.string.settings_openwatch_group_body,
    ),
    DEVICE_SYNC(
        titleRes = R.string.settings_device_sync_group_title,
        summaryRes = R.string.settings_device_sync_group_body,
    ),

    DATA_SHARING(
        titleRes = R.string.settings_data_sharing_group_title,
        summaryRes = R.string.settings_data_sharing_group_body,
    ),
    HEALTH_CONNECT(
        titleRes = R.string.settings_health_connect_group_title,
        summaryRes = R.string.settings_health_connect_group_body,
    ),
    DEBUG_DIAGNOSTICS(
        titleRes = R.string.settings_debug_diagnostics_group_title,
        summaryRes = R.string.settings_debug_diagnostics_group_body,
    ),
}

/** The groups of the settings root, in order. The first needs no heading: it opens the page. */
internal enum class SettingsArea(@param:StringRes val titleRes: Int?) {
    APP(null),
    TRACKING(R.string.settings_area_tracking),
    DEVICES(R.string.settings_area_devices),
    DATA(R.string.settings_area_data),
}

internal val SettingsSection.area: SettingsArea
    get() = when (this) {
        SettingsSection.DISPLAY,
        SettingsSection.HAVEN,
        -> SettingsArea.APP
        SettingsSection.ACTIVITIES,
        SettingsSection.NUTRITION,
        SettingsSection.BODY_PROFILE,
        SettingsSection.VITALS,
        SettingsSection.RECOVERY,
        SettingsSection.CYCLE,
        -> SettingsArea.TRACKING
        SettingsSection.OPENWATCH,
        SettingsSection.SENSORS,
        SettingsSection.DEVICE_SYNC,
        -> SettingsArea.DEVICES
        SettingsSection.HEALTH_CONNECT,
        SettingsSection.DATA_SHARING,
        SettingsSection.DATA_IMPORT,
        SettingsSection.DEBUG_DIAGNOSTICS,
        -> SettingsArea.DATA
    }
