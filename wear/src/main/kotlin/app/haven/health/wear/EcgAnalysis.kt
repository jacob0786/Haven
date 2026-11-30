package app.haven.health.wear

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Heartbeats from a single-lead ECG recorded at the watch's button, for a wellness readout:
 * heart rate and how regular the beat-to-beat intervals were. Not a diagnosis.
 *
 * R peaks are found the Pan–Tompkins way, simplified: a derivative to favour the steep QRS,
 * squared, a 120 ms moving-window integral, an adaptive threshold between the signal and
 * noise levels, and a 250 ms refractory period. Pure Kotlin, unit tested.
 */
object EcgAnalysis {

    data class Result(
        val beats: Int,
        val bpm: Int,
        /** Coefficient of variation of the beat-to-beat intervals. */
        val intervalVariation: Double,
        val regular: Boolean,
        /** Share of the recording with a usable signal (not flat, not clipped). */
        val quality: Double,
        val peaks: IntArray,
    )

    /** The sample rate the platform names for its ECG tracker. */
    const val SAMPLE_RATE = 500

    fun analyse(signal: FloatArray, sampleRate: Int = SAMPLE_RATE): Result? {
        val n = signal.size
        if (n < sampleRate * 5) return null
        // Baseline wander out: subtract a 0.4 s moving mean.
        val w = (0.4 * sampleRate).toInt()
        val x = DoubleArray(n)
        var acc = 0.0
        for (i in 0 until n) {
            acc += signal[i]
            if (i >= w) acc -= signal[i - w]
            x[i] = signal[i] - acc / minOf(i + 1, w)
        }
        val quality = quality(x, sampleRate)
        // Derivative, squared, integrated over 120 ms.
        val d = DoubleArray(n)
        for (i in 2 until n - 2) d[i] = (-x[i - 2] - 2 * x[i - 1] + 2 * x[i + 1] + x[i + 2]) / 8.0
        val win = (0.12 * sampleRate).toInt()
        val mwi = DoubleArray(n)
        acc = 0.0
        for (i in 0 until n) {
            acc += d[i] * d[i]
            if (i >= win) acc -= d[i - win] * d[i - win]
            mwi[i] = acc / win
        }
        // Learn the levels over the first two seconds.
        val learn = mwi.copyOfRange(0, minOf(n, 2 * sampleRate))
        var signalLevel = (learn.maxOrNull() ?: 0.0) * 0.5
        var noiseLevel = learn.average() * 0.5
        val refractory = (0.25 * sampleRate).toInt()
        val peaks = ArrayList<Int>()
        var i = 1
        while (i < n - 1) {
            val isLocalMax = mwi[i] > mwi[i - 1] && mwi[i] >= mwi[i + 1]
            if (isLocalMax) {
                val threshold = noiseLevel + 0.25 * (signalLevel - noiseLevel)
                if (mwi[i] > threshold && (peaks.isEmpty() || i - peaks.last() > refractory)) {
                    // The R peak is the largest |x| within ±75 ms of the integrator's peak (shifted back by the window).
                    val c = (i - win / 2).coerceIn(0, n - 1)
                    val r = (0.075 * sampleRate).toInt()
                    var best = c
                    for (j in maxOf(0, c - r)..minOf(n - 1, c + r)) if (abs(x[j]) > abs(x[best])) best = j
                    if (peaks.isEmpty() || best - peaks.last() > refractory) peaks += best
                    signalLevel = 0.125 * mwi[i] + 0.875 * signalLevel
                } else {
                    noiseLevel = 0.125 * mwi[i] + 0.875 * noiseLevel
                }
            }
            i++
        }
        if (peaks.size < 4) return Result(peaks.size, 0, 0.0, false, quality, peaks.toIntArray())
        val rr = (1 until peaks.size).map { (peaks[it] - peaks[it - 1]).toDouble() / sampleRate }
            .filter { it in 0.3..2.0 }
        if (rr.size < 3) return Result(peaks.size, 0, 0.0, false, quality, peaks.toIntArray())
        val mean = rr.average()
        val sd = sqrt(rr.sumOf { (it - mean) * (it - mean) } / (rr.size - 1))
        val cv = sd / mean
        val median = rr.sorted()[rr.size / 2]
        return Result(peaks.size, (60.0 / median).toInt(), cv, cv < REGULAR_CV, quality, peaks.toIntArray())
    }

    /** Below this variation the intervals read as a regular pattern. */
    const val REGULAR_CV = 0.12

    private fun quality(x: DoubleArray, sampleRate: Int): Double {
        val seg = sampleRate / 2
        var ok = 0; var total = 0
        var s = 0
        while (s + seg <= x.size) {
            var min = Double.MAX_VALUE; var max = -Double.MAX_VALUE
            for (j in s until s + seg) { min = minOf(min, x[j]); max = maxOf(max, x[j]) }
            val range = max - min
            if (range > 1e-4 && range < 1e4) ok++
            total++; s += seg
        }
        return if (total == 0) 0.0 else ok.toDouble() / total
    }

    /**
     * Picks the ECG channel from the platform's values without a published layout: the float
     * column whose samples vary most, among columns that are not constant flags.
     */
    fun pickChannel(columns: List<FloatArray>): Int {
        var best = -1
        var bestSd = 0.0
        columns.forEachIndexed { c, v ->
            if (v.size < 10) return@forEachIndexed
            val m = v.average()
            val sd = sqrt(v.sumOf { ((it - m) * (it - m)).toDouble() } / v.size)
            val distinct = v.asSequence().take(500).distinct().count()
            if (distinct > 20 && sd > bestSd) { best = c; bestSd = sd }
        }
        return best
    }
}
