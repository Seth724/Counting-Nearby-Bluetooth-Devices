package com.group4.blecount.core

/** Fixed numbers from the experiment plan in our proposal. */
object ExperimentRules {
    /** Every run is one continuous 60-second scan. */
    const val RUN_DURATION_MS = 60_000L

    /** Cumulative counts are read at 10, 30 and 60 s of the same scan ("our own twist"). */
    val CHECKPOINTS_MS = listOf(10_000L, 30_000L, 60_000L)

    /**
     * Minimum pause between scans. Android blocks apps that start more than about
     * five scans in 30 seconds; a 15-second gap keeps us far below that limit.
     */
    const val MIN_GAP_MS = 15_000L

    /** Two advertisers (A and B) are active in every formal run. */
    const val TRUE_COUNT = 2

    val DISTANCES_M = listOf(1, 3, 5)
    val REPETITIONS = listOf(1, 2, 3)

    /**
     * Milliseconds the operator must still wait before starting another scan (0 = go).
     * Both times come from the monotonic clock (SystemClock.elapsedRealtime).
     * If [lastScanActivityMs] is in the future, the phone was rebooted, so no wait is needed.
     */
    fun remainingGapMs(nowMs: Long, lastScanActivityMs: Long?): Long {
        if (lastScanActivityMs == null || lastScanActivityMs > nowMs) return 0
        return (MIN_GAP_MS - (nowMs - lastScanActivityMs)).coerceAtLeast(0)
    }

    /**
     * Experiment-rule reason why a run may not start yet, or null if it may.
     * (Bluetooth/permission problems are checked separately by BleSupport.)
     */
    fun startBlocker(runType: RunType, advAConfirmed: Boolean, advBConfirmed: Boolean, gapRemainingMs: Long): String? {
        if (runType == RunType.FORMAL && !(advAConfirmed && advBConfirmed)) {
            return "Formal run: look at A and B, check both screens say ADVERTISING, then tick both boxes."
        }
        if (gapRemainingMs > 0) {
            val seconds = (gapRemainingMs + 999) / 1000
            return "Wait $seconds s before the next scan (at least 15 s between scans)."
        }
        return null
    }
}
