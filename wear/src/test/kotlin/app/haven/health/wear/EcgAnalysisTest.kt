package app.haven.health.wear

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcgAnalysisTest {
    private val fs = EcgAnalysis.SAMPLE_RATE

    /** A synthetic ECG: P, QRS and T waves on each beat, baseline wander and noise. */
    private fun ecg(beatTimes: List<Double>, seconds: Double, noise: Double = 0.02, seed: Int = 1): FloatArray {
        val r = Random(seed)
        val n = (seconds * fs).toInt()
        return FloatArray(n) { i ->
            val t = i.toDouble() / fs
            var v = 0.15 * sin(2 * PI * 0.3 * t) // breathing wander
            for (b in beatTimes) {
                val dt = t - b
                if (dt < -0.3 || dt > 0.5) continue
                v += 0.12 * exp(-((dt + 0.16) / 0.025).let { it * it })  // P
                v += -0.15 * exp(-((dt + 0.025) / 0.008).let { it * it }) // Q
                v += 1.2 * exp(-(dt / 0.01).let { it * it })              // R
                v += -0.25 * exp(-((dt - 0.03) / 0.01).let { it * it })   // S
                v += 0.3 * exp(-((dt - 0.25) / 0.05).let { it * it })     // T
            }
            (v + noise * (r.nextDouble() * 2 - 1)).toFloat()
        }
    }

    private fun regular(bpm: Int, seconds: Double) = generateSequence(0.4) { it + 60.0 / bpm }.takeWhile { it < seconds }.toList()

    @Test fun findsRateAtRest() {
        for (bpm in listOf(50, 72, 120)) {
            val res = EcgAnalysis.analyse(ecg(regular(bpm, 30.0), 30.0))
            assertNotNull(res)
            assertTrue("bpm $bpm got ${res!!.bpm}", kotlin.math.abs(res.bpm - bpm) <= 2)
            assertTrue("regular at $bpm (cv ${res.intervalVariation})", res.regular)
            assertTrue(res.quality > 0.9)
        }
    }

    @Test fun irregularRhythmIsFlagged() {
        val r = Random(7)
        val beats = generateSequence(0.4) { it + 0.45 + r.nextDouble() * 0.7 }.takeWhile { it < 30.0 }.toList()
        val res = EcgAnalysis.analyse(ecg(beats, 30.0))!!
        assertFalse("cv ${res.intervalVariation}", res.regular)
        assertEquals(beats.size.toDouble(), res.beats.toDouble(), 2.0)
    }

    @Test fun flatLineHasNoBeatsAndPoorQuality() {
        val res = EcgAnalysis.analyse(FloatArray(30 * fs))!!
        assertTrue(res.beats < 4 && res.bpm == 0 && res.quality < 0.1)
    }

    @Test fun tooShortIsRejected() {
        assertEquals(null, EcgAnalysis.analyse(FloatArray(2 * fs)))
    }

    @Test fun picksTheWaveformColumn() {
        val wave = ecg(regular(70, 10.0), 10.0)
        val flag = FloatArray(wave.size) { 0f }
        val seq = FloatArray(wave.size) { (it % 3).toFloat() }
        assertEquals(1, EcgAnalysis.pickChannel(listOf(flag, wave, seq)))
    }
}
