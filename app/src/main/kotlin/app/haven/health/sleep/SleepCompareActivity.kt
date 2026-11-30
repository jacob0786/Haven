package app.haven.health.sleep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.haven.health.HavenPrefs
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import tech.mmarca.openvitals.ui.theme.OpenVitalsTheme

/**
 * Sleep accuracy check: Haven's watch estimate against Samsung Health, night by night, from
 * what both wrote to Health Connect. Helps decide whether Haven alone is enough.
 */
class SleepCompareActivity : ComponentActivity() {

    data class Night(val date: LocalDate, val result: SleepComparison.Result)

    sealed class State {
        object Loading : State()
        data class Error(val message: String) : State()
        data class Ready(val nights: List<Night>, val havenNights: Int, val samsungNights: Int) : State()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        HavenPrefs.applyScreenshotPolicy(this)
        setContent { OpenVitalsTheme { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }

    private suspend fun load(): State = runCatching {
        val hc = HealthConnectClient.getOrCreate(this)
        val zone = ZoneId.systemDefault()
        val end = Instant.now()
        val start = LocalDate.now().minusDays(14).atStartOfDay(zone).toInstant()
        suspend fun read(pkg: String) = hc.readRecords(
            ReadRecordsRequest(
                SleepSessionRecord::class,
                TimeRangeFilter.between(start, end),
                dataOriginFilter = setOf(DataOrigin(pkg)),
            ),
        ).records
        val haven = read(packageName)
        val samsung = read(SAMSUNG_HEALTH)
        fun byNight(rs: List<SleepSessionRecord>) = rs.groupBy { it.endTime.atZone(zone).toLocalDate() }
        val h = byNight(haven)
        val s = byNight(samsung)
        fun segs(rs: List<SleepSessionRecord>) = rs.flatMap { r ->
            if (r.stages.isEmpty()) listOf(SleepComparison.Segment(r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), 2))
            else r.stages.map { SleepComparison.Segment(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.stage) }
        }
        val nights = h.keys.intersect(s.keys).sortedDescending().mapNotNull { d ->
            SleepComparison.compare(segs(h.getValue(d)), segs(s.getValue(d)))?.let { Night(d, it) }
        }
        State.Ready(nights, h.size, s.size)
    }.getOrElse { State.Error(it.message ?: "Couldn't read sleep from Health Connect") }

    @Composable
    private fun Screen() {
        var state by remember { mutableStateOf<State>(State.Loading) }
        LaunchedEffect(Unit) { state = load() }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            Text("Sleep accuracy check", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Haven's watch estimate compared with Samsung Health, minute by minute, for nights both recorded.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            when (val s = state) {
                State.Loading -> CircularProgressIndicator()
                is State.Error -> Text(s.message, color = MaterialTheme.colorScheme.error)
                is State.Ready -> Results(s)
            }
        }
    }

    @Composable
    private fun Results(s: State.Ready) {
        if (s.nights.isEmpty()) {
            Text(
                "No night recorded by both yet (Haven: ${s.havenNights}, Samsung Health: ${s.samsungNights} in the last 14 days). " +
                    "Wear your watch to bed with both the Haven watch app and Samsung Health tracking sleep, and keep " +
                    "Samsung Health's Health Connect sharing on, then check back after a few nights.",
                style = MaterialTheme.typography.bodyLarge,
            )
            return
        }
        val sw = s.nights.map { it.result.sleepWakeAgreement }.average()
        val st = s.nights.map { it.result.stageAgreement }.average()
        val kappa = s.nights.map { it.result.stageKappa }.average()
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("${s.nights.size} nights compared", style = MaterialTheme.typography.titleMedium)
                Text("Asleep vs awake agree: ${pct(sw)}", style = MaterialTheme.typography.bodyLarge)
                Text("Same stage: ${pct(st)} (${kappaWord(kappa)} agreement)", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                Text(verdict(sw, kappa), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.nights) { n -> NightCard(n) }
        }
    }

    @Composable
    private fun NightCard(n: Night) {
        val r = n.result
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(n.date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), style = MaterialTheme.typography.titleSmall)
                Text("Asleep/awake ${pct(r.sleepWakeAgreement)} · same stage ${pct(r.stageAgreement)}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("", Modifier.weight(1.2f))
                    listOf("Deep", "Light", "REM", "Awake").forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall) }
                }
                StageRow("Haven", r.minutesA)
                StageRow("Samsung", r.minutesB)
            }
        }
    }

    @Composable
    private fun StageRow(name: String, m: Map<SleepComparison.Stage, Int>) {
        Row(Modifier.fillMaxWidth()) {
            Text(name, Modifier.weight(1.2f), style = MaterialTheme.typography.bodySmall)
            listOf(SleepComparison.Stage.DEEP, SleepComparison.Stage.LIGHT, SleepComparison.Stage.REM, SleepComparison.Stage.AWAKE)
                .forEach { Text(hm(m[it] ?: 0), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall) }
        }
    }

    private fun pct(x: Double) = "${(x * 100).toInt()}%"
    private fun hm(min: Int) = if (min >= 60) "${min / 60}h${(min % 60).toString().padStart(2, '0')}" else "${min}m"
    private fun kappaWord(k: Double) = when {
        k >= 0.6 -> "good"
        k >= 0.4 -> "moderate"
        k >= 0.2 -> "fair"
        else -> "weak"
    }
    private fun verdict(sw: Double, k: Double) = when {
        sw >= 0.9 && k >= 0.4 -> "Haven's sleep times and stages track Samsung's closely. Relying on Haven alone should lose little."
        sw >= 0.85 -> "Haven gets when you slept right, but its stages differ from Samsung's. Keep Samsung Health if stages matter to you."
        else -> "Haven and Samsung disagree on when you were asleep. Give it more nights, and check the Haven watch app is recording overnight."
    }

    companion object {
        const val SAMSUNG_HEALTH = "com.sec.android.app.shealth"
    }
}
