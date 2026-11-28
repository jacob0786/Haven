package app.haven.health

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.BloodGlucose
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Pressure
import androidx.health.connect.client.units.Volume
import app.haven.health.legacy.RecordCipher
import app.haven.health.legacy.Vault
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject

/**
 * Moves what only Haven 1.x held (manual logs and phone step totals) into Health Connect, where
 * Haven 2 reads everything. Watch data is not copied: it is still in Health Connect already.
 * Every record carries a stable clientRecordId, so running the import twice never duplicates.
 */
object LegacyImport {
    private const val DB = "haven.db"
    private const val VAULT_PREFS = "haven_vault"

    /** The Health Connect permissions the import writes with. */
    val writePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(HydrationRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getWritePermission(BloodPressureRecord::class),
        HealthPermission.getWritePermission(BloodGlucoseRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
    )

    fun hasLegacyData(c: Context): Boolean =
        c.getDatabasePath(DB).exists() &&
            c.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE).contains("wrapped_dek")

    data class Outcome(val imported: Int, val skipped: Int, val notes: List<String>, val error: String? = null)

    /** Call right after a successful biometric/PIN prompt (the vault key has a 30 s window). */
    suspend fun run(c: Context): Outcome {
        val cipher: RecordCipher = try {
            Vault(c).unlock()
        } catch (e: Vault.InvalidatedException) {
            return Outcome(0, 0, emptyList(), "Haven 1's key was reset by Android (the screen lock changed), so its data can't be read.")
        } catch (e: Vault.NeedsAuthException) {
            return Outcome(0, 0, emptyList(), "The unlock expired. Try again.")
        }
        val zone = ZoneId.systemDefault()
        val records = mutableListOf<Record>()
        val notes = mutableListOf<String>()
        var skipped = 0
        try {
            SQLiteDatabase.openDatabase(c.getDatabasePath(DB).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.query("rec", arrayOf("kind", "k", "v"), "kind IN ('log','phone')", null, null, null, null).use { cur ->
                    while (cur.moveToNext()) {
                        val kind = cur.getString(0)
                        val key = cur.getString(1)
                        val json = runCatching {
                            JSONObject(String(cipher.open(kind, key, cur.getBlob(2)), Charsets.UTF_8))
                        }.getOrNull()
                        if (json == null) { skipped++; continue }
                        val rec = if (kind == "phone") phoneSteps(key, json, zone) else logRecord(key, json, zone, notes)
                        if (rec != null) records += rec else if (kind != "phone") skipped += 0
                    }
                }
            }
        } finally {
            cipher.destroy()
        }
        if (records.isEmpty()) return Outcome(0, skipped, notes)
        val hc = HealthConnectClient.getOrCreate(c)
        val granted = hc.permissionController.getGrantedPermissions()
        val allowed = records.filter { HealthPermission.getWritePermission(it::class) in granted }
        allowed.chunked(500).forEach { hc.insertRecords(it) }
        return Outcome(allowed.size, skipped + (records.size - allowed.size), notes)
    }

    private fun meta(id: String) = Metadata.manualEntry(clientRecordId = "haven1-$id")

    private fun logRecord(id: String, o: JSONObject, zone: ZoneId, notes: MutableList<String>): Record? {
        val t = Instant.ofEpochMilli(o.optLong("ts"))
        val off = zone.rules.getOffset(t)
        val v = o.optDouble("value", Double.NaN)
        return when (o.optString("type")) {
            "water" -> if (v > 0) HydrationRecord(
                startTime = t, startZoneOffset = off, endTime = t.plusSeconds(60), endZoneOffset = off,
                volume = Volume.milliliters(v), metadata = meta(id),
            ) else null
            "weight" -> if (v > 0) WeightRecord(time = t, zoneOffset = off, weight = Mass.kilograms(v), metadata = meta(id)) else null
            "bp" -> {
                val d = o.optDouble("value2", Double.NaN)
                if (v > 0 && d > 0) BloodPressureRecord(
                    time = t, zoneOffset = off,
                    systolic = Pressure.millimetersOfMercury(v), diastolic = Pressure.millimetersOfMercury(d),
                    bodyPosition = BloodPressureRecord.BODY_POSITION_UNKNOWN,
                    measurementLocation = BloodPressureRecord.MEASUREMENT_LOCATION_UNKNOWN,
                    metadata = meta(id),
                ) else null
            }
            "glucose" -> if (v > 0) BloodGlucoseRecord(
                time = t, zoneOffset = off, level = BloodGlucose.millimolesPerLiter(v),
                specimenSource = BloodGlucoseRecord.SPECIMEN_SOURCE_UNKNOWN,
                mealType = MealType.MEAL_TYPE_UNKNOWN,
                relationToMeal = BloodGlucoseRecord.RELATION_TO_MEAL_UNKNOWN,
                metadata = meta(id),
            ) else null
            "pulse" -> if (v in 30.0..250.0) HeartRateRecord(
                startTime = t, startZoneOffset = off, endTime = t.plusSeconds(20), endZoneOffset = off,
                samples = listOf(HeartRateRecord.Sample(time = t, beatsPerMinute = v.toLong())),
                metadata = Metadata.activelyRecorded(clientRecordId = "haven1-$id", device = Device(type = Device.TYPE_PHONE)),
            ) else null
            "mood" -> {
                val names = listOf("Low", "Meh", "Okay", "Good", "Great")
                names.getOrNull(v.toInt() - 1)?.let { notes += "${o.optString("day")}  Mood: $it" }
                null
            }
            "note" -> {
                o.optString("note").takeIf { it.isNotBlank() }?.let { notes += "${o.optString("day")}  $it" }
                null
            }
            else -> null
        }
    }

    private fun phoneSteps(day: String, o: JSONObject, zone: ZoneId): Record? {
        val steps = o.optLong("steps", 0)
        if (steps <= 0) return null
        val d = runCatching { LocalDate.parse(day) }.getOrNull() ?: return null
        val start = d.atStartOfDay(zone).toInstant()
        val end = minOf(d.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now())
        if (!end.isAfter(start)) return null
        return StepsRecord(
            startTime = start, startZoneOffset = zone.rules.getOffset(start),
            endTime = end, endZoneOffset = zone.rules.getOffset(end),
            count = steps,
            metadata = Metadata.autoRecorded(clientRecordId = "haven1-phone-$day", device = Device(type = Device.TYPE_PHONE)),
        )
    }

    /** Removes Haven 1's database, settings and its hardware key once the import is done. */
    fun deleteLegacyData(c: Context) {
        runCatching { Vault(c).destroy() }
        c.deleteDatabase(DB)
        listOf("haven_vault", "haven_settings", "haven_sync", "haven_phone").forEach {
            c.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
            File(c.applicationInfo.dataDir, "shared_prefs/$it.xml").delete()
        }
        runCatching {
            val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias("haven_sensor_inbox_v1")) ks.deleteEntry("haven_sensor_inbox_v1")
        }
        File(c.filesDir, "last_crash.txt").delete()
    }
}
