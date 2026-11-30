package app.haven.health.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import app.haven.health.HavenPrefs
import app.haven.health.LegacyImport
import app.haven.health.sync.PhoneStepsWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.mmarca.openvitals.ui.components.OpenVitalsCard

/** Haven's own settings: screenshots, phone sensors, the Haven 1 import and the credits. */
@Composable
fun HavenSettingsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()

    var blockShots by remember { mutableStateOf(HavenPrefs.blockScreenshots(context)) }
    var phoneSteps by remember {
        mutableStateOf(
            HavenPrefs.phoneStepsEnabled(context) &&
                context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var legacy by remember { mutableStateOf(LegacyImport.hasLegacyData(context)) }
    var importResult by remember { mutableStateOf<LegacyImport.Outcome?>(null) }
    var importing by remember { mutableStateOf(false) }
    // null = this phone's Health Connect has no background-read grant; true/false = granted or not.
    var bgRead by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        bgRead = runCatching {
            val hc = HealthConnectClient.getOrCreate(context)
            val available = hc.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            if (!available) null
            else HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in hc.permissionController.getGrantedPermissions()
        }.getOrNull()
    }
    val bgReadLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        val ok = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted
        bgRead = ok
        if (ok) tech.mmarca.openvitals.features.homewidgets.refreshPlacedHomeWidgets(context)
    }

    fun enablePhoneSteps() {
        HavenPrefs.setPhoneStepsEnabled(context, true)
        PhoneStepsWorker.schedule(context)
        phoneSteps = true
        Toast.makeText(context, "Phone step counting is on", Toast.LENGTH_SHORT).show()
    }

    val hcStepsLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (HealthPermission.getWritePermission(StepsRecord::class) in granted) enablePhoneSteps()
        else Toast.makeText(context, "Haven needs permission to save steps to Health Connect", Toast.LENGTH_LONG).show()
    }
    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) hcStepsLauncher.launch(setOf(HealthPermission.getWritePermission(StepsRecord::class)))
        else Toast.makeText(context, "Phone step counting needs the physical activity permission", Toast.LENGTH_LONG).show()
    }

    fun startImport() {
        val act = activity ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prompt = BiometricPrompt.Builder(act)
            .setTitle("Unlock Haven 1 data")
            .setSubtitle("Use your fingerprint, face or phone PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(CancellationSignal(), act.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                importing = true
                scope.launch {
                    val out = withContext(Dispatchers.IO) {
                        runCatching { LegacyImport.run(context) }
                            .getOrElse { LegacyImport.Outcome(0, 0, emptyList(), it.message ?: "Import failed") }
                    }
                    importing = false
                    importResult = out
                }
            }
        })
    }
    val importPermsLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        startImport()
    }

    OpenVitalsCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Haven privacy and phone sensors", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                "Haven has no internet access. Your data stays on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ToggleRow(
                title = "Block screenshots",
                body = if (blockShots) "Screenshots and screen recording of Haven are blocked." else "Screenshots of Haven are allowed.",
                checked = blockShots,
            ) { on ->
                HavenPrefs.setBlockScreenshots(context, on)
                blockShots = on
                activity?.let(HavenPrefs::applyScreenshotPolicy)
            }

            bgRead?.let { on ->
                ToggleRow(
                    title = "Widget background updates",
                    body = if (on) "Home-screen widgets refresh while Haven is closed."
                    else "Allow Health Connect reads in the background so home-screen widgets stay current.",
                    checked = on,
                ) { want ->
                    if (want) bgReadLauncher.launch(setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND))
                    else Toast.makeText(context, "Turn this off in Health Connect → App permissions → Haven", Toast.LENGTH_LONG).show()
                }
            }

            if (PhoneStepsWorker.hasSensor(context)) {
                ToggleRow(
                    title = "Phone step counting",
                    body = "Counts steps with the phone's pedometer every 15 minutes and saves them to Health Connect.",
                    checked = phoneSteps,
                ) { on ->
                    if (on) {
                        if (context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED) {
                            hcStepsLauncher.launch(setOf(HealthPermission.getWritePermission(StepsRecord::class)))
                        } else {
                            activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                        }
                    } else {
                        HavenPrefs.setPhoneStepsEnabled(context, false)
                        PhoneStepsWorker.cancel(context)
                        phoneSteps = false
                    }
                }
            }

            ActionRow(
                title = "Check your pulse with the camera",
                body = "Fingertip over the rear camera and flash for 20 seconds. A spot check, not a medical device.",
            ) { context.startActivity(Intent(context, PulseCheckActivity::class.java)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ActionRow(
                title = "Sleep accuracy check",
                body = "Compares Haven's watch sleep stages with Samsung Health's, night by night.",
            ) { context.startActivity(Intent(context, app.haven.health.sleep.SleepCompareActivity::class.java)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ActionRow(
                title = "Snore detection",
                body = "Phone by the bed listens for snoring overnight. Only counts are kept, never audio.",
            ) { context.startActivity(Intent(context, app.haven.health.snore.SnoreActivity::class.java)) }

            if (legacy) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                ActionRow(
                    title = if (importing) "Importing your Haven 1 data…" else "Import your Haven 1 data",
                    body = "Moves the water, weight, blood pressure, glucose, pulse checks and phone steps you logged in Haven 1 into Health Connect.",
                ) { if (!importing) importPermsLauncher.launch(LegacyImport.writePermissions) }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                "Haven is built on OpenVitals and OpenWatch by Manuel Marcatili, free software under the " +
                    "GNU Affero General Public License v3. Haven's source: github.com/jacob0786/haven",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    importResult?.let { r ->
        AlertDialog(
            onDismissRequest = { importResult = null },
            title = { Text(if (r.error != null) "Import didn't finish" else "Haven 1 data imported") },
            text = {
                Text(
                    r.error ?: buildString {
                        append("${r.imported} entries were saved to Health Connect.")
                        if (r.skipped > 0) append(" ${r.skipped} couldn't be imported.")
                        if (r.notes.isNotEmpty()) append("\n\n${r.notes.size} notes and moods have no Health Connect type. Copy them before deleting Haven 1's data.")
                        append("\n\nDelete Haven 1's old encrypted files now?")
                    },
                )
            },
            confirmButton = {
                if (r.error == null) {
                    TextButton(onClick = {
                        LegacyImport.deleteLegacyData(context)
                        legacy = false
                        importResult = null
                        Toast.makeText(context, "Haven 1 data deleted", Toast.LENGTH_SHORT).show()
                    }) { Text("Delete old data") }
                }
            },
            dismissButton = {
                Row {
                    if (r.notes.isNotEmpty()) {
                        TextButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Haven 1 notes", r.notes.joinToString("\n")))
                            Toast.makeText(context, "Notes copied", Toast.LENGTH_SHORT).show()
                        }) { Text("Copy notes") }
                    }
                    TextButton(onClick = { importResult = null }) { Text("Keep for now") }
                }
            },
        )
    }
}

@Composable
private fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ActionRow(title: String, body: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
