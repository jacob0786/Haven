package app.haven.health.snore

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Finds snoring in microphone audio, on the phone, as it arrives; nothing is kept but counts.
 * Snoring is told from other night sounds by three things together:
 *  - loud events of 0.3 to 3.5 s that rise clearly above the room's noise floor,
 *  - most of their energy low (a snore is a low rumble; speech and clatter are brighter),
 *  - repeating with a breathing rhythm (2.5 to 10 s apart), at least three in a row.
 * Pure Kotlin, fed 16-bit mono PCM at [sampleRate], so it is unit tested with synthetic sound.
 */
class SnoreDetector(private val sampleRate: Int = 16_000) {

    data class Event(val startMillis: Long, val durationMillis: Long, val lowRatio: Double, val levelDb: Double)

    /** One snoring minute (its start) and how many snores it held. */
    data class Summary(
        val snoreEvents: Int,
        val snoringMinutes: Int,
        val longestEpisodeMinutes: Int,
        val minuteCounts: Map<Long, Int>,
        val loudestDb: Double,
    )

    private val frameSamples = sampleRate / 20 // 50 ms frames
    private var frameFill = 0
    private var sumSq = 0.0
    private var lowSumSq = 0.0
    // One-pole low-pass near 500 Hz isolates the rumble.
    private val alpha = run {
        val rc = 1.0 / (2 * Math.PI * 500.0)
        val dt = 1.0 / sampleRate
        dt / (rc + dt)
    }
    private var lowState = 0.0
    private var frameIndex = 0L
    private var noiseDb = -60.0

    private var inEvent = false
    private var eventFrames = 0
    private var eventLowSum = 0.0
    private var eventPeakDb = -120.0
    private var quietRun = 0

    private val candidates = ArrayList<Event>()
    private val confirmed = ArrayList<Event>()

    /** Feeds samples recorded starting at [startMillis] (wall clock of the first sample). */
    fun feed(pcm: ShortArray, count: Int, startMillis: Long) {
        for (i in 0 until count) {
            val x = pcm[i] / 32768.0
            lowState += alpha * (x - lowState)
            sumSq += x * x
            lowSumSq += lowState * lowState
            frameFill++
            if (frameFill == frameSamples) {
                val frameMillis = startMillis + ((i + 1 - frameSamples).toLong() * 1000 / sampleRate)
                closeFrame(frameMillis)
            }
        }
    }

    private fun closeFrame(frameMillis: Long) {
        val rms = sqrt(sumSq / frameSamples)
        val db = 20 * log10(max(rms, 1e-6))
        val low = if (sumSq > 0) (lowSumSq / sumSq).coerceIn(0.0, 1.0) else 0.0
        sumSq = 0.0; lowSumSq = 0.0; frameFill = 0
        frameIndex++

        val loud = db > noiseDb + RISE_DB && db > ABS_FLOOR_DB
        if (loud) {
            if (!inEvent) { inEvent = true; eventFrames = 0; eventLowSum = 0.0; eventPeakDb = -120.0; startMillisOfEvent = frameMillis }
            eventFrames++; eventLowSum += low; eventPeakDb = max(eventPeakDb, db); quietRun = 0
        } else {
            // The noise floor follows quiet frames only, slowly, so a long snore cannot raise it.
            noiseDb += (db - noiseDb) * if (db < noiseDb) 0.2 else 0.01
            if (inEvent) {
                quietRun++
                if (quietRun >= GAP_FRAMES) closeEvent()
            }
        }
    }

    private var startMillisOfEvent = 0L

    private fun closeEvent() {
        inEvent = false
        val ms = eventFrames * FRAME_MS
        val lowRatio = if (eventFrames == 0) 0.0 else eventLowSum / eventFrames
        if (ms in MIN_EVENT_MS..MAX_EVENT_MS && lowRatio >= MIN_LOW_RATIO) {
            candidates += Event(startMillisOfEvent, ms, lowRatio, eventPeakDb)
            confirmRhythm()
        } else {
            candidates.clear() // a non-snore sound breaks the run
        }
    }

    /** Keeps candidates that sit in a breathing-rhythm run of at least [MIN_RUN]. */
    private fun confirmRhythm() {
        // Drop the run's head when the newest gap breaks the rhythm.
        while (candidates.size >= 2) {
            val gap = candidates.last().startMillis - candidates[candidates.size - 2].startMillis
            if (gap in MIN_GAP_MS..MAX_GAP_MS) break
            val last = candidates.last(); candidates.clear(); candidates += last
        }
        if (candidates.size >= MIN_RUN) {
            for (e in candidates) if (confirmed.none { it.startMillis == e.startMillis }) confirmed += e
        }
    }

    /** Closes any open event and summarises the night so far. */
    fun summary(): Summary {
        if (inEvent) closeEvent()
        val perMinute = confirmed.groupingBy { it.startMillis / 60_000 * 60_000 }.eachCount()
        val snoringMinutes = perMinute.filterValues { it >= 2 }.keys.sorted()
        var longest = 0; var run = 0; var prev = Long.MIN_VALUE
        for (m in snoringMinutes) {
            run = if (m - prev <= 2 * 60_000) run + 1 else 1
            longest = maxOf(longest, run); prev = m
        }
        return Summary(confirmed.size, snoringMinutes.size, longest, perMinute, confirmed.maxOfOrNull { it.levelDb } ?: -120.0)
    }

    companion object {
        private const val FRAME_MS = 50L
        private const val RISE_DB = 9.0
        private const val ABS_FLOOR_DB = -55.0
        private const val GAP_FRAMES = 4 // 200 ms of quiet closes an event
        private const val MIN_EVENT_MS = 300L
        private const val MAX_EVENT_MS = 3_500L
        private const val MIN_LOW_RATIO = 0.55
        private const val MIN_GAP_MS = 2_500L
        private const val MAX_GAP_MS = 10_000L
        private const val MIN_RUN = 3

    }
}
