package app.haven.health.wear

import android.Manifest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import tech.mmarca.openwatch.wear.samsung.RawPoint
import tech.mmarca.openwatch.wear.samsung.SamsungHealthPlatform
import tech.mmarca.openwatch.wear.ui.theme.OpenWatchWearTheme

/**
 * Experimental on-demand sensors through the Samsung Health Platform: a 30-second ECG and a
 * body-composition probe. Works only where the platform lets Haven in (Health Platform
 * Developer Mode). Wellness readings only, not a medical device.
 */
class HavenSensorsActivity : ComponentActivity() {

    private sealed class Ui {
        object Idle : Ui()
        data class Ecg(val secondsLeft: Int, val wave: FloatArray, val note: String) : Ui()
        data class EcgDone(val text: String) : Ui()
        data class Bia(val secondsLeft: Int, val points: Int) : Ui()
        data class Message(val title: String, val text: String) : Ui()
    }

    private var ui by mutableStateOf<Ui>(Ui.Idle)
    private val handler = Handler(Looper.getMainLooper())
    private var platform: SamsungHealthPlatform? = null
    private val points = ArrayList<RawPoint>()
    private var activeType: String? = null
    private var fallbackTried = false
    private var startedAt = 0L

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        askPermissions.launch(arrayOf(Manifest.permission.BODY_SENSORS, ADDITIONAL_HEALTH_DATA))
        setContent { OpenWatchWearTheme { Screen() } }
    }

    override fun onStop() {
        super.onStop()
        if (activeType != null) {
            stopTracking()
            ui = Ui.Message("Stopped", "Measurement stopped when the screen left. Start it again and keep this screen open.")
        }
    }

    // ---- measurement control ----

    private fun begin(type: String, seconds: Int) {
        if (!SamsungHealthPlatform.isInstalled(this)) {
            ui = Ui.Message("Not available", "This watch has no Samsung Health Platform.")
            return
        }
        points.clear()
        startedAt = System.currentTimeMillis()
        val p = platform ?: SamsungHealthPlatform(this, handler) { onFailure() }.also { platform = it }
        if (!p.start()) { onFailure(); return }
        activeType = type
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        p.track(
            type,
            SamsungHealthPlatform.Tracker(
                onPoints = { batch -> points.addAll(batch); if (points.size > MAX_POINTS) points.subList(0, points.size - MAX_POINTS).clear() },
                onFlushed = {},
                onError = { onFailure() },
            ),
        )
        tick(type, seconds)
    }

    private fun tick(type: String, total: Int) {
        if (activeType != type) return
        val elapsed = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        val left = total - elapsed
        if (type.startsWith("ECG")) {
            if (elapsed >= 5 && points.isEmpty() && !fallbackTried && type == ECG_TYPE) {
                // Some firmware names the tracker plainly.
                fallbackTried = true
                stopTracking(); begin(ECG_FALLBACK, total); return
            }
            ui = Ui.Ecg(left.coerceAtLeast(0), liveWave(), if (points.isEmpty()) "Waiting for signal… rest a fingertip on the top button" else "Keep still, finger on the top button")
        } else {
            ui = Ui.Bia(left.coerceAtLeast(0), points.size)
        }
        if (left <= 0) finish(type) else handler.postDelayed({ tick(type, total) }, 250)
    }

    private fun finish(type: String) {
        val captured = ArrayList(points)
        stopTracking()
        if (type.startsWith("ECG")) finishEcg(type, captured) else finishBia(captured)
    }

    private fun stopTracking() {
        activeType?.let { platform?.untrack(it) }
        activeType = null
        handler.removeCallbacksAndMessages(null)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun onFailure() {
        if (activeType == null) return
        stopTracking()
        ui = Ui.Message("Samsung said no", DEV_MODE_HINT)
    }

    // ---- ECG ----

    private fun columns(ps: List<RawPoint>): List<FloatArray> {
        val width = ps.maxOfOrNull { it.floats.size } ?: 0
        return (0 until width).map { c -> FloatArray(ps.size) { i -> ps[i].floats.getOrElse(c) { 0f } } }
    }

    private fun liveWave(): FloatArray {
        val recent = points.takeLast(EcgAnalysis.SAMPLE_RATE * 4)
        val cols = columns(recent)
        if (cols.isEmpty()) return FloatArray(0)
        val c = EcgAnalysis.pickChannel(cols).coerceAtLeast(0)
        return cols[c]
    }

    private fun finishEcg(type: String, ps: List<RawPoint>) {
        if (ps.isEmpty()) { ui = Ui.Message("No ECG signal", DEV_MODE_HINT); return }
        val cols = columns(ps)
        val channel = EcgAnalysis.pickChannel(cols)
        val rate = estimateRate(ps)
        val result = if (channel >= 0) EcgAnalysis.analyse(cols[channel], rate) else null
        save("ecg", JSONObject().apply {
            put("type", type); put("startedAt", startedAt); put("sampleRate", rate); put("channel", channel)
            result?.let { put("bpm", it.bpm); put("beats", it.beats); put("regular", it.regular); put("intervalVariation", it.intervalVariation); put("quality", it.quality) }
            if (channel >= 0) put("signal", JSONArray().apply { cols[channel].forEach { put(it.toDouble()) } })
        })
        ui = Ui.EcgDone(
            when {
                result == null -> "Recorded ${ps.size} samples, but the trace was too noisy to read. Saved. Try again with your arm resting and a light fingertip touch."
                result.quality < 0.4 -> "About ${result.bpm} bpm, but the trace was noisy, so treat it loosely. Saved."
                else -> "${result.bpm} bpm, ${if (result.regular) "regular rhythm" else "irregular rhythm"}. Saved." +
                    if (!result.regular) "\n\nAn irregular reading isn't a diagnosis. If you feel unwell or keep seeing this, speak to a doctor." else ""
            },
        )
    }

    private fun estimateRate(ps: List<RawPoint>): Int {
        if (ps.size < 100) return EcgAnalysis.SAMPLE_RATE
        val span = ps.last().epochMillis - ps.first().epochMillis
        if (span <= 0) return EcgAnalysis.SAMPLE_RATE
        val r = ((ps.size - 1) * 1000.0 / span).toInt()
        return if (r in 100..1000) r else EcgAnalysis.SAMPLE_RATE
    }

    // ---- body composition probe ----

    private fun finishBia(ps: List<RawPoint>) {
        save("bia", JSONObject().apply {
            put("type", BIA_TYPE); put("startedAt", startedAt)
            put("points", JSONArray().apply {
                ps.takeLast(50).forEach { p ->
                    put(JSONObject().apply {
                        put("t", p.epochMillis)
                        put("ints", JSONArray().apply { p.ints.forEach { put(it) } })
                        put("floats", JSONArray().apply { p.floats.forEach { put(it.toDouble()) } })
                    })
                }
            })
        })
        ui = if (ps.isEmpty()) {
            Ui.Message("No reply", "The body composition sensor sent nothing. Samsung may keep it for its own app on this watch. $DEV_MODE_HINT")
        } else {
            val last = ps.last()
            Ui.Message(
                "Raw reply saved",
                "Got ${ps.size} readings. Last one:\nints ${last.ints.joinToString()}\nfloats ${last.floats.joinToString { "%.2f".format(it) }}\n\n" +
                    "Haven can't turn these into body fat yet. Screenshot this and send it so the format can be decoded.",
            )
        }
    }

    private fun save(kind: String, json: JSONObject) {
        runCatching {
            val dir = File(filesDir, kind).apply { mkdirs() }
            File(dir, "$kind-$startedAt.json").writeText(json.toString())
        }
    }

    // ---- UI ----

    @Composable
    private fun Screen() {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val s = ui) {
                Ui.Idle -> {
                    Text("Haven sensors", style = MaterialTheme.typography.titleMedium)
                    Text("Experimental. Not a medical device.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Button(onClick = { fallbackTried = false; begin(ECG_TYPE, ECG_SECONDS) }, modifier = Modifier.fillMaxWidth()) { Text("ECG, 30 seconds") }
                    Button(onClick = { begin(BIA_TYPE, BIA_SECONDS) }, modifier = Modifier.fillMaxWidth()) { Text("Body composition probe") }
                    Text("For body composition, rest two fingers on both buttons and keep your arms off your body.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
                is Ui.Ecg -> {
                    Text("${s.secondsLeft}s", style = MaterialTheme.typography.titleLarge)
                    Wave(s.wave)
                    Text(s.note, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Button(onClick = { stopTracking(); ui = Ui.Idle }) { Text("Cancel") }
                }
                is Ui.EcgDone -> {
                    Text("ECG", style = MaterialTheme.typography.titleMedium)
                    Text(s.text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    Button(onClick = { ui = Ui.Idle }) { Text("Done") }
                }
                is Ui.Bia -> {
                    Text("${s.secondsLeft}s", style = MaterialTheme.typography.titleLarge)
                    Text("Fingers on both buttons. Readings so far: ${s.points}", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Button(onClick = { stopTracking(); ui = Ui.Idle }) { Text("Cancel") }
                }
                is Ui.Message -> {
                    Text(s.title, style = MaterialTheme.typography.titleMedium)
                    Text(s.text, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    Button(onClick = { ui = Ui.Idle }) { Text("Back") }
                }
            }
        }
    }

    @Composable
    private fun Wave(w: FloatArray) {
        val color = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxWidth().height(70.dp)) {
            if (w.size < 2) return@Canvas
            val lo = w.min(); val hi = w.max(); val range = (hi - lo).takeIf { it > 0f } ?: 1f
            val step = size.width / (w.size - 1)
            var prev = Offset(0f, size.height * (1 - (w[0] - lo) / range))
            val stride = maxOf(1, w.size / 400)
            var i = stride
            while (i < w.size) {
                val pt = Offset(i * step, size.height * (1 - (w[i] - lo) / range))
                drawLine(color, prev, pt, strokeWidth = 2f)
                prev = pt
                i += stride
            }
        }
        Spacer(Modifier.height(2.dp))
    }

    companion object {
        const val ADDITIONAL_HEALTH_DATA = "com.samsung.android.hardware.sensormanager.permission.READ_ADDITIONAL_HEALTH_DATA"
        const val ECG_TYPE = "ECG_ON_DEMAND"
        const val ECG_FALLBACK = "ECG"
        const val BIA_TYPE = "BIA_ON_DEMAND"
        const val ECG_SECONDS = 30
        const val BIA_SECONDS = 20
        const val MAX_POINTS = 500 * 40
        const val DEV_MODE_HINT =
            "Samsung only lets approved apps use this sensor. To allow Haven: on the watch open Settings → Apps → " +
                "Health Platform, tap the title about 10 times until \"Developer mode\" appears, turn it on, then try again."
    }
}
