package app.haven.health.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import app.haven.health.HavenPrefs
import app.haven.health.sensors.PulseMeter
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch
import tech.mmarca.openvitals.ui.theme.OpenVitalsTheme

/**
 * Camera pulse check: fingertip over the rear camera and flash. Frames are reduced to a single
 * brightness number in memory and discarded; nothing is recorded but the final pulse, which is
 * saved to Health Connect only if you allow it.
 */
class PulseCheckActivity : ComponentActivity() {
    private var meter: PulseMeter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        HavenPrefs.applyScreenshotPolicy(this)
        setContent { OpenVitalsTheme { Surface(Modifier.fillMaxSize()) { PulseScreen() } } }
    }

    override fun onStop() {
        super.onStop()
        meter?.stop() // release the camera and torch whenever the screen goes away
        meter = null
    }

    @Composable
    private fun PulseScreen() {
        var status by remember { mutableStateOf("Cover the rear camera and flash with your fingertip, then tap Start.") }
        var progress by remember { mutableStateOf(0f) }
        var running by remember { mutableStateOf(false) }
        var bpm by remember { mutableStateOf<Int?>(null) }
        var saved by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        fun start() {
            bpm = null; saved = false; running = true; progress = 0f
            status = "Starting the camera…"
            meter?.stop()
            meter = PulseMeter(this).also {
                it.startCamera(object : PulseMeter.Listener {
                    override fun onProgress(secondsLeft: Int, fingerDetected: Boolean, signal: Double) {
                        progress = (PulseMeter.SECONDS - secondsLeft) / PulseMeter.SECONDS.toFloat()
                        status = if (fingerDetected) "Measuring… keep still ($secondsLeft s)" else "Place your fingertip over the camera and flash"
                    }
                    override fun onResult(result: Int, message: String) {
                        running = false; bpm = result; status = message; meter = null
                    }
                    override fun onError(message: String) {
                        running = false; status = message; meter = null
                    }
                })
            }
        }

        val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) start() else status = "Camera permission is needed for the pulse check."
        }
        val savePermLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            if (HealthPermission.getWritePermission(HeartRateRecord::class) in granted) bpm?.let { b -> scope.launch { saved = save(b) } }
        }
        DisposableEffect(Unit) { onDispose { meter?.stop() } }

        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Pulse check", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(24.dp))
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(180.dp)) {
                CircularProgressIndicator(progress = { if (running) progress else if (bpm != null) 1f else 0f }, modifier = Modifier.size(180.dp), strokeWidth = 8.dp)
                Text(bpm?.toString() ?: "–", style = MaterialTheme.typography.displayLarge)
            }
            Text("bpm", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Text(status, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(24.dp))
            if (!running) {
                Button(onClick = {
                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start()
                    else cameraLauncher.launch(Manifest.permission.CAMERA)
                }, modifier = Modifier.fillMaxWidth()) { Text(if (bpm == null) "Start" else "Measure again") }
            }
            if (bpm != null && !saved) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    savePermLauncher.launch(setOf(HealthPermission.getWritePermission(HeartRateRecord::class)))
                }, modifier = Modifier.fillMaxWidth()) { Text("Save to Health Connect") }
            }
            if (saved) Text("Saved to Health Connect", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                "A wellness spot check, not a medical device. The camera image is analysed in memory and never stored.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    private suspend fun save(bpm: Int): Boolean = runCatching {
        val now = Instant.now()
        val start = now.minusSeconds(PulseMeter.SECONDS.toLong())
        val off = ZoneId.systemDefault().rules.getOffset(now)
        HealthConnectClient.getOrCreate(this).insertRecords(
            listOf(
                HeartRateRecord(
                    startTime = start, startZoneOffset = off, endTime = now, endZoneOffset = off,
                    samples = listOf(HeartRateRecord.Sample(time = now, beatsPerMinute = bpm.toLong())),
                    metadata = Metadata.activelyRecorded(device = Device(type = Device.TYPE_PHONE)),
                ),
            ),
        )
        true
    }.getOrDefault(false)
}
