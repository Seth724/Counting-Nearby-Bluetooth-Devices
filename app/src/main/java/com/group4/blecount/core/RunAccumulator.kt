package com.group4.blecount.core

/**
 * Counts distinct advertisers during ONE run. Used live on the scanner screen and
 * again at export time (so the screen and runs.csv always use the same rule).
 *
 * "Distinct" means distinct hashed token. Hearing A ten times adds ten packets to A's
 * statistics but the count stays 1, because every A packet carries the same token.
 * We never look at Bluetooth addresses, so Android's address randomisation cannot
 * inflate the count.
 *
 * Checkpoint counts are cumulative: the count at 30 s is the number of tokens whose FIRST
 * packet was received at or before 30 000 ms. So for each token we remember when it was
 * first seen.
 */
class RunAccumulator(private val durationMs: Long = ExperimentRules.RUN_DURATION_MS) {

    class Device(val hashedToken: String, val role: Role, val checkCode: String?) {
        var firstSeenMs: Long = Long.MAX_VALUE
            private set
        var packets: Int = 0
            private set
        var lastRssi: Int = 0
            private set
        internal var rssiSum: Long = 0
            private set

        val meanRssi: Double get() = rssiSum.toDouble() / packets

        internal fun add(elapsedMs: Long, rssiDbm: Int) {
            // min() because callbacks can occasionally arrive slightly out of order.
            firstSeenMs = minOf(firstSeenMs, elapsedMs)
            packets += 1
            lastRssi = rssiDbm
            rssiSum += rssiDbm
        }
    }

    private val devicesByToken = LinkedHashMap<String, Device>()

    /**
     * Adds one received advertisement. Returns false (and ignores it) if it was received
     * after the end of the 60-second window.
     */
    fun add(elapsedMs: Long, hashedToken: String, role: Role, rssiDbm: Int, checkCode: String? = null): Boolean {
        if (elapsedMs > durationMs) return false
        val device = devicesByToken.getOrPut(hashedToken) { Device(hashedToken, role, checkCode) }
        device.add(elapsedMs, rssiDbm)
        return true
    }

    /** Distinct devices heard so far in this run. */
    val distinctCount: Int get() = devicesByToken.size

    /** Distinct devices whose first packet arrived at or before [limitMs] (inclusive). */
    fun countAt(limitMs: Long): Int = devicesByToken.values.count { it.firstSeenMs <= limitMs }

    /**
     * Count at each checkpoint. A checkpoint the scan never reached (interrupted run)
     * gets a null count instead of a misleading number.
     */
    fun checkpointCounts(reachedMs: Long): List<CheckpointCount> =
        ExperimentRules.CHECKPOINTS_MS.map { cp -> CheckpointCount(cp, if (reachedMs >= cp) countAt(cp) else null) }

    fun devices(): List<Device> =
        devicesByToken.values.sortedWith(compareBy<Device>({ it.role.label }, { it.firstSeenMs }))

    /** Totals for one label. If a label was never heard, firstHeardMs and meanRssiDbm are null (missing). */
    fun roleSummary(role: Role): RoleSummary {
        val ofRole = devicesByToken.values.filter { it.role == role }
        val packets = ofRole.sumOf { it.packets }
        if (packets == 0) return RoleSummary(0, null, null)
        return RoleSummary(
            packets = packets,
            firstHeardMs = ofRole.minOf { it.firstSeenMs },
            meanRssiDbm = ofRole.sumOf { it.rssiSum }.toDouble() / packets,
        )
    }
}

data class CheckpointCount(val atMs: Long, val count: Int?)

data class RoleSummary(val packets: Int, val firstHeardMs: Long?, val meanRssiDbm: Double?)

/** Everything runs.csv needs about one run, recomputed from its saved observations. */
data class RunSummary(
    val checkpoints: List<CheckpointCount>,
    val distinctTokens: Int,
    val a: RoleSummary,
    val b: RoleSummary,
    val observationCount: Int,
) {
    companion object {
        fun from(observations: List<ObservationRecord>, reachedMs: Long): RunSummary {
            val acc = RunAccumulator()
            var used = 0
            for (o in observations) {
                if (acc.add(o.elapsedMs, o.hashedToken, o.role, o.rssiDbm)) used++
            }
            return RunSummary(
                checkpoints = acc.checkpointCounts(reachedMs),
                distinctTokens = acc.distinctCount,
                a = acc.roleSummary(Role.A),
                b = acc.roleSummary(Role.B),
                observationCount = used,
            )
        }
    }
}
