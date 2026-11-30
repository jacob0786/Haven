package app.haven.health.snore

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.haven.health.HavenPrefs
import java.text.DateFormat
import java.util.Date
import org.json.JSONObject
import tech.mmarca.openvitals.ui.theme.OpenVitalsTheme

class SnoreActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        HavenPrefs.applyScreenshotPolicy(this)
        setContent { OpenVitalsTheme { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }

    @Composable
    private fun Screen() {
        val context = LocalContext.current
        val live by SnoreService.live.collectAsState()
        var nights by remember { mutableStateOf(emptyList<JSONObject>()) }
        LaunchedEffect(live.running) { nights = SnoreService.nights(context) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
            if (r[Manifest.permission.RECORD_AUDIO] == true) SnoreService.start(context)
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Snore detection", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Put your phone near the bed, plugged in. Haven listens for the rhythm of snoring and keeps only counts. No audio is ever recorded or saved, and Haven has no internet access.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (live.running) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Listening since ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(live.startedAt))}", style = MaterialTheme.typography.titleMedium)
                        Text("${live.events} snores so far, ${live.minutes} minutes with snoring", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Button(onClick = { SnoreService.stop(context) }, Modifier.fillMaxWidth()) { Text("Stop and save") }
            } else {
                Button(onClick = {
                    val needed = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (needed.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) SnoreService.start(context)
                    else ask.launch(needed.toTypedArray())
                }, Modifier.fillMaxWidth()) { Text("Start listening") }
            }
            Spacer(Modifier.height(4.dp))
            Text("Past nights", style = MaterialTheme.typography.titleMedium)
            if (nights.isEmpty()) Text("Nothing yet. Start listening at bedtime and stop when you wake.", style = MaterialTheme.typography.bodyMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(nights) { n -> NightCard(n) }
            }
        }
    }

    @Composable
    private fun NightCard(n: JSONObject) {
        val start = n.optLong("start"); val end = n.optLong("end")
        val hours = (end - start) / 3_600_000.0
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(start)), style = MaterialTheme.typography.titleSmall)
                Text("%.1f h listened · %d snores · %d min snoring".format(hours, n.optInt("events"), n.optInt("snoringMinutes")), style = MaterialTheme.typography.bodyMedium)
                if (n.optInt("longestEpisodeMinutes") > 0) Text("Longest stretch ${n.optInt("longestEpisodeMinutes")} min", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
