package app.haven.health.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.haven.health.HavenPrefs
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Phone pedometer: every 15 minutes, reads the phone's hardware step counter and writes the
 * steps taken since the last reading to Health Connect as a phone-recorded StepsRecord. Health
 * Connect's data-source priority then decides how phone and watch steps combine, so the two are
 * never simply added together. Works offline; nothing leaves the phone.
 */
class PhoneStepsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val c = applicationContext
        if (!HavenPrefs.phoneStepsEnabled(c)) return Result.success()
        if (c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) {
            return Result.success()
        }
        val counter = readCounter(c) ?: return Result.success()
        val boot = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0)
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastCounter = prefs.getLong(KEY_COUNTER, -1)
        val lastBoot = prefs.getInt(KEY_BOOT, -1)
        val lastAt = prefs.getLong(KEY_AT, 0)
        val now = Instant.now()
        val delta = when {
            lastCounter < 0 -> 0L                                  // first reading: baseline only
            boot != lastBoot || counter < lastCounter -> counter   // the phone restarted
            else -> counter - lastCounter
        }.let { if (it > 60_000) 0 else it }                       // ignore sensor glitches
        prefs.edit().putLong(KEY_COUNTER, counter).putInt(KEY_BOOT, boot).putLong(KEY_AT, now.toEpochMilli()).apply()
        if (delta <= 0 || lastAt <= 0) return Result.success()

        val start = Instant.ofEpochMilli(lastAt).coerceAtLeast(now.minusSeconds(6 * 3600))
        if (!start.isBefore(now)) return Result.success()
        return runCatching {
            val hc = HealthConnectClient.getOrCreate(c)
            val granted = hc.permissionController.getGrantedPermissions()
            if (HealthPermission.getWritePermission(StepsRecord::class) !in granted) return Result.success()
            val zone = ZoneId.systemDefault().rules
            hc.insertRecords(
                listOf(
                    StepsRecord(
                        startTime = start,
                        startZoneOffset = zone.getOffset(start),
                        endTime = now,
                        endZoneOffset = zone.getOffset(now),
                        count = delta,
                        metadata = Metadata.autoRecorded(device = Device(type = Device.TYPE_PHONE)),
                    ),
                ),
            )
            Result.success()
        }.getOrElse { Result.retry() }
    }

    private suspend fun readCounter(c: Context): Long? {
        val sm = c.getSystemService(SensorManager::class.java) ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        return withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) {
                        sm.unregisterListener(this)
                        if (cont.isActive) cont.resume(e.values[0].toLong())
                    }
                    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
                }
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                cont.invokeOnCancellation { sm.unregisterListener(listener) }
            }
        }
    }

    companion object {
        private const val WORK = "haven-phone-steps"
        private const val PREFS = "haven2_phone_steps"
        private const val KEY_COUNTER = "counter"
        private const val KEY_BOOT = "boot"
        private const val KEY_AT = "at"

        fun hasSensor(c: Context): Boolean =
            c.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

        fun schedule(c: Context) {
            val request = PeriodicWorkRequestBuilder<PhoneStepsWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(c: Context) {
            WorkManager.getInstance(c).cancelUniqueWork(WORK)
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }
}
