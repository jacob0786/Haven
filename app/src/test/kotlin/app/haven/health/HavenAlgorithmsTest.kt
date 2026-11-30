package app.haven.health

import app.haven.health.sleep.SleepComparison
import app.haven.health.sleep.SleepComparison.Segment
import app.haven.health.snore.SnoreDetector
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HavenAlgorithmsTest {

    // ------------------------------------------------------------ sleep comparison
    private val t0 = 1_700_000_000_000L - (1_700_000_000_000L % 60_000)
    private fun seg(fromMin: Int, toMin: Int, stage: Int) = Segment(t0 + fromMin * 60_000L, t0 + toMin * 60_000L, stage)

    @Test fun identicalNightsAgreeFully() {
        val night = listOf(seg(0, 30, 4), seg(30, 90, 5), seg(90, 120, 6), seg(120, 125, 1))
        val r = SleepComparison.compare(night, night)!!
        assertEquals(125, r.overlapMinutes)
        assertEquals(1.0, r.sleepWakeAgreement, 1e-9)
        assertEquals(1.0, r.stageAgreement, 1e-9)
        assertEquals(1.0, r.stageKappa, 1e-9)
        assertEquals(60, r.minutesA[SleepComparison.Stage.DEEP])
    }

    @Test fun partialAgreement() {
        val a = listOf(seg(0, 60, 4), seg(60, 120, 5))           // light then deep
        val b = listOf(seg(0, 60, 4), seg(60, 90, 5), seg(90, 120, 6)) // light, deep, REM
        val r = SleepComparison.compare(a, b)!!
        assertEquals(1.0, r.sleepWakeAgreement, 1e-9)
        assertEquals(0.75, r.stageAgreement, 1e-9)
        assertTrue(r.stageKappa in 0.4..0.75)
    }

    @Test fun wakeDisagreement() {
        val a = listOf(seg(0, 100, 4))
        val b = listOf(seg(0, 50, 4), seg(50, 100, 1))
        assertEquals(0.5, SleepComparison.compare(a, b)!!.sleepWakeAgreement, 1e-9)
    }

    @Test fun noOverlapIsNull() {
        assertNull(SleepComparison.compare(listOf(seg(0, 10, 4)), listOf(seg(20, 30, 4))))
    }

    @Test fun unstagedCountsForSleepWakeOnly() {
        val r = SleepComparison.compare(listOf(seg(0, 60, 2)), listOf(seg(0, 60, 5)))!!
        assertEquals(1.0, r.sleepWakeAgreement, 1e-9)
        assertEquals(0.0, r.stageAgreement, 1e-9)
    }

    // ------------------------------------------------------------ snoring
    private val fs = 16_000

    /** Feeds [seconds] of audio from [gen] (sample index -> -1..1) in 100 ms chunks. */
    private fun run(seconds: Int, gen: (Int) -> Double): SnoreDetector.Summary {
        val d = SnoreDetector(fs)
        val chunk = ShortArray(fs / 10)
        var i = 0
        val total = seconds * fs
        while (i < total) {
            val n = minOf(chunk.size, total - i)
            for (k in 0 until n) chunk[k] = (gen(i + k).coerceIn(-1.0, 1.0) * 32767).toInt().toShort()
            d.feed(chunk, n, t0 + i * 1000L / fs)
            i += n
        }
        return d.summary()
    }

    private val rnd = Random(3)
    private fun roomNoise() = 0.002 * (rnd.nextDouble() * 2 - 1)

    @Test fun rhythmicLowRumbleIsSnoring() {
        // A 1.2 s, 120 Hz rumble with harmonics every 4.5 s, for five minutes.
        val s = run(300) { i ->
            val t = i.toDouble() / fs
            val phase = t % 4.5
            val env = if (phase < 1.2) sin(PI * phase / 1.2) else 0.0
            env * (0.25 * sin(2 * PI * 120 * t) + 0.08 * sin(2 * PI * 240 * t)) + roomNoise()
        }
        assertTrue("events ${s.snoreEvents}", s.snoreEvents >= 50)
        assertTrue("minutes ${s.snoringMinutes}", s.snoringMinutes >= 4)
    }

    @Test fun steadyFanIsNotSnoring() {
        val s = run(120) { i -> 0.05 * sin(2 * PI * 100 * i / fs) + roomNoise() }
        assertEquals(0, s.snoreEvents)
    }

    @Test fun brightClatterIsNotSnoring() {
        val r = Random(9)
        val s = run(120) { i ->
            val t = i.toDouble() / fs
            val phase = t % 4.0
            if (phase < 0.5) 0.3 * (r.nextDouble() * 2 - 1) else roomNoise() // white-noise bursts (bright)
        }
        assertEquals(0, s.snoreEvents)
    }

    @Test fun singleCoughIsNotSnoring() {
        val s = run(60) { i ->
            val t = i.toDouble() / fs
            if (t in 10.0..10.6) 0.4 * sin(2 * PI * 150 * t) else roomNoise()
        }
        assertEquals(0, s.snoreEvents)
    }

    @Test fun irregularLowSoundsAreNotSnoring() {
        // Low thumps at irregular, too-long gaps (footsteps, a door).
        val starts = listOf(5.0, 21.0, 22.0, 40.0, 70.0, 71.5)
        val s = run(90) { i ->
            val t = i.toDouble() / fs
            if (starts.any { t in it..(it + 0.5) }) 0.3 * sin(2 * PI * 90 * t) else roomNoise()
        }
        assertEquals(0, s.snoreEvents)
    }
}
