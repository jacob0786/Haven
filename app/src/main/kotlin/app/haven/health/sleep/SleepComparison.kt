package app.haven.health.sleep

/**
 * Compares two sources' sleep stages for the same night, minute by minute: Haven's watch
 * estimate against Samsung Health's. Pure, so it is unit tested. Health Connect stage codes:
 * 1 awake, 2 sleeping (unstaged), 3 out of bed, 4 light, 5 deep, 6 REM, 7 awake in bed.
 */
object SleepComparison {

    enum class Stage { AWAKE, LIGHT, DEEP, REM, ASLEEP_UNSTAGED }

    data class Segment(val startMillis: Long, val endMillis: Long, val hcStage: Int)

    data class Result(
        /** Minutes both sources covered. */
        val overlapMinutes: Int,
        /** Share of those minutes where both agree on asleep vs awake. */
        val sleepWakeAgreement: Double,
        /** Share where both name the same stage, counting only minutes both staged. */
        val stageAgreement: Double,
        /** Cohen's kappa for the stage agreement (0 = chance, 1 = perfect). */
        val stageKappa: Double,
        /** Minutes per stage: first Haven, then Samsung. */
        val minutesA: Map<Stage, Int>,
        val minutesB: Map<Stage, Int>,
    )

    fun stageOf(hc: Int): Stage? = when (hc) {
        1, 3, 7 -> Stage.AWAKE
        4 -> Stage.LIGHT
        5 -> Stage.DEEP
        6 -> Stage.REM
        2 -> Stage.ASLEEP_UNSTAGED
        else -> null
    }

    /** One stage per whole minute; a minute takes the stage covering most of it. */
    fun minutes(segments: List<Segment>): Map<Long, Stage> {
        val out = HashMap<Long, Stage>()
        val cover = HashMap<Long, Long>()
        for (s in segments) {
            val stage = stageOf(s.hcStage) ?: continue
            if (s.endMillis <= s.startMillis) continue
            var m = s.startMillis / MINUTE
            while (m * MINUTE < s.endMillis) {
                val from = maxOf(s.startMillis, m * MINUTE)
                val to = minOf(s.endMillis, (m + 1) * MINUTE)
                val ms = to - from
                if (ms > (cover[m] ?: 0)) { cover[m] = ms; out[m] = stage }
                m++
            }
        }
        return out
    }

    fun compare(a: List<Segment>, b: List<Segment>): Result? {
        val ma = minutes(a)
        val mb = minutes(b)
        val both = ma.keys.intersect(mb.keys)
        if (both.isEmpty()) return null
        var sw = 0
        var stagedBoth = 0
        var same = 0
        val staged = listOf(Stage.AWAKE, Stage.LIGHT, Stage.DEEP, Stage.REM)
        val countA = HashMap<Stage, Int>()
        val countB = HashMap<Stage, Int>()
        for (m in both) {
            val x = ma.getValue(m)
            val y = mb.getValue(m)
            if ((x == Stage.AWAKE) == (y == Stage.AWAKE)) sw++
            if (x in staged && y in staged) {
                stagedBoth++
                countA[x] = (countA[x] ?: 0) + 1
                countB[y] = (countB[y] ?: 0) + 1
                if (x == y) same++
            }
        }
        val po = if (stagedBoth == 0) 0.0 else same.toDouble() / stagedBoth
        val pe = if (stagedBoth == 0) 0.0 else staged.sumOf {
            (countA[it] ?: 0).toDouble() / stagedBoth * (countB[it] ?: 0).toDouble() / stagedBoth
        }
        val kappa = if (stagedBoth == 0 || pe >= 1.0) 0.0 else (po - pe) / (1 - pe)
        return Result(
            overlapMinutes = both.size,
            sleepWakeAgreement = sw.toDouble() / both.size,
            stageAgreement = po,
            stageKappa = kappa,
            minutesA = Stage.entries.associateWith { s -> ma.values.count { it == s } },
            minutesB = Stage.entries.associateWith { s -> mb.values.count { it == s } },
        )
    }

    private const val MINUTE = 60_000L
}
