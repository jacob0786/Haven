package app.haven.health.snore

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Overnight snore listening. Audio is analysed in memory frame by frame and thrown away;
 * nothing is recorded or saved except the per-night counts.
 */
class SnoreService : Service() {

    data class Live(val running: Boolean, val startedAt: Long, val events: Int, val minutes: Int)

    @Volatile private var running = false
    private var worker: Thread? = null
    private var startedAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopListening(); return START_NOT_STICKY }
        if (running) return START_STICKY
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { stopSelf(); return START_NOT_STICKY }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        startListening()
        return START_STICKY
    }

    override fun onDestroy() { stopListening(); super.onDestroy() }

    private fun startListening() {
        running = true
        startedAt = System.currentTimeMillis()
        state.value = Live(true, startedAt, 0, 0)
        worker = Thread({ loop() }, "haven-snore").apply { start() }
    }

    @Suppress("MissingPermission")
    private fun loop() {
        val rate = 16_000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate))
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { running = false; stopSelf(); return }
        val detector = SnoreDetector(rate)
        val buf = ShortArray(rate / 10)
        var samples = 0L
        var lastPublish = 0L
        rec.startRecording()
        try {
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                detector.feed(buf, n, startedAt + samples * 1000 / rate)
                samples += n
                val now = System.currentTimeMillis()
                if (now - lastPublish > 30_000) {
                    lastPublish = now
                    val s = detector.summary()
                    state.value = Live(true, startedAt, s.snoreEvents, s.snoringMinutes)
                }
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
            buf.fill(0)
            save(detector.summary(), System.currentTimeMillis())
        }
    }

    private fun save(s: SnoreDetector.Summary, endedAt: Long) {
        if (endedAt - startedAt < 60_000) return
        runCatching {
            val dir = File(filesDir, "snore").apply { mkdirs() }
            File(dir, "night-$startedAt.json").writeText(
                JSONObject().apply {
                    put("start", startedAt); put("end", endedAt)
                    put("events", s.snoreEvents); put("snoringMinutes", s.snoringMinutes)
                    put("longestEpisodeMinutes", s.longestEpisodeMinutes); put("loudestDb", s.loudestDb)
                    put("perMinute", JSONObject().apply { s.minuteCounts.forEach { (m, c) -> put(m.toString(), c) } })
                }.toString(),
            )
        }
    }

    private fun stopListening() {
        running = false
        worker?.join(3_000)
        worker = null
        state.value = state.value.copy(running = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Snore listening", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, SnoreActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, SnoreService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Listening for snoring")
            .setContentText("Nothing is recorded. Only counts are kept.")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "haven_snore"
        private const val NOTIFICATION_ID = 4711
        const val ACTION_STOP = "app.haven.health.snore.STOP"
        val state = MutableStateFlow(Live(false, 0, 0, 0))
        val live: StateFlow<Live> get() = state

        fun start(c: Context) = c.startForegroundService(Intent(c, SnoreService::class.java))
        fun stop(c: Context) = c.startService(Intent(c, SnoreService::class.java).setAction(ACTION_STOP))

        fun nights(c: Context): List<JSONObject> =
            File(c.filesDir, "snore").listFiles { f -> f.name.endsWith(".json") }.orEmpty()
                .mapNotNull { runCatching { JSONObject(it.readText()) }.getOrNull() }
                .sortedByDescending { it.optLong("start") }
    }
}
