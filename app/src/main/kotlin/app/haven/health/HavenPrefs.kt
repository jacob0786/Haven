package app.haven.health

import android.app.Activity
import android.content.Context
import android.view.WindowManager

/** Haven's own settings, kept apart from the upstream OpenVitals/OpenWatch preferences. */
object HavenPrefs {
    private const val FILE = "haven2_settings"
    private const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
    private const val KEY_PHONE_STEPS = "phone_steps_enabled"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Screenshots are allowed by default; blocking them is opt-in. */
    fun blockScreenshots(c: Context): Boolean = prefs(c).getBoolean(KEY_BLOCK_SCREENSHOTS, false)

    fun setBlockScreenshots(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_BLOCK_SCREENSHOTS, on).apply()
    }

    fun phoneStepsEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_PHONE_STEPS, false)

    fun setPhoneStepsEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(KEY_PHONE_STEPS, on).apply()
    }

    /** Applies the screenshot setting to an activity window (FLAG_SECURE). */
    fun applyScreenshotPolicy(activity: Activity) {
        if (blockScreenshots(activity)) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
