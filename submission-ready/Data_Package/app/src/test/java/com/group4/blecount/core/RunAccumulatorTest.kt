package com.group4.blecount.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Software tests with made-up numbers. These are NOT experiment measurements. */
class RunAccumulatorTest {

    @Test
    fun repeatedTokenCountsAsOneDevice() {
        val acc = RunAccumulator()
        repeat(10) { i -> acc.add(elapsedMs = 1_000L + i * 500, hashedToken = "tokA", role = Role.A, rssiDbm = -60 - i) }
        assertEquals(1, acc.distinctCount)
        assertEquals(10, acc.roleSummary(Role.A).packets)
        assertEquals(1, acc.countAt(60_000))
    }

    @Test
    fun twoDistinctSendersCountAsTwo() {
        val acc = RunAccumulator()
        acc.add(500, "tokA", Role.A, -55)
        acc.add(700, "tokB", Role.B, -70)
        acc.add(900, "tokA", Role.A, -57)
        assertEquals(2, acc.distinctCount)
        assertEquals(listOf(2, 2, 2), acc.checkpointCounts(60_000).map { it.count })
    }

    @Test
    fun zeroDetectionsGiveZeroCountsAndMissingRssi() {
        val acc = RunAccumulator()
        assertEquals(listOf(0, 0, 0), acc.checkpointCounts(60_000).map { it.count })
        val a = acc.roleSummary(Role.A)
        assertEquals(0, a.packets)
        assertNull(a.firstHeardMs)
        assertNull(a.meanRssiDbm) // missing, not 0
    }

    @Test
    fun checkpointBoundariesAreInclusive() {
        val acc = RunAccumulator()
        acc.add(10_000, "exactly10s", Role.A, -60) // counts by 10 s
        acc.add(10_001, "justAfter10s", Role.B, -60) // counts only by 30 s
        acc.add(30_000, "exactly30s", Role.B, -60) // counts by 30 s
        acc.add(60_000, "exactly60s", Role.A, -60) // counts by 60 s
        assertEquals(listOf(1, 3, 4), acc.checkpointCounts(60_000).map { it.count })
    }

    @Test
    fun packetsAfterSixtySecondsAreIgnored() {
        val acc = RunAccumulator()
        assertFalse(acc.add(60_001, "late", Role.A, -60))
        assertTrue(acc.add(59_999, "onTime", Role.B, -60))
        assertEquals(1, acc.distinctCount)
    }

    @Test
    fun firstSeenUsesEarliestTimeEvenIfCallbacksArriveOutOfOrder() {
        val acc = RunAccumulator()
        acc.add(12_000, "tokA", Role.A, -60)
        acc.add(9_000, "tokA", Role.A, -61)
        assertEquals(1, acc.countAt(10_000))
    }

    @Test
    fun interruptedRunHasNoCountForCheckpointsNotReached() {
        val acc = RunAccumulator()
        acc.add(4_000, "tokA", Role.A, -60)
        acc.add(15_000, "tokB", Role.B, -60)
        val counts = acc.checkpointCounts(reachedMs = 23_400) // stopped at 23.4 s
        assertEquals(1, counts[0].count)
        assertNull(counts[1].count)
        assertNull(counts[2].count)
    }

    @Test
    fun meanRssiPerRole() {
        val acc = RunAccumulator()
        acc.add(1_000, "tokA", Role.A, -60)
        acc.add(2_000, "tokA", Role.A, -70)
        assertEquals(-65.0, acc.roleSummary(Role.A).meanRssiDbm!!, 1e-9)
        assertEquals(1_000L, acc.roleSummary(Role.A).firstHeardMs)
    }

    @Test
    fun runSummaryFromSavedObservations() {
        fun obs(ms: Long, token: String, role: Role, rssi: Int) = ObservationRecord(
            "TEST-RUN", ms, ms + 3, role, token, rssi, ScanModeOption.LOW_POWER, 3, AdvMode.LOW_POWER, TxPower.MEDIUM,
        )
        val s = RunSummary.from(
            listOf(obs(8_000, "tokA", Role.A, -70), obs(25_000, "tokB", Role.B, -80), obs(26_000, "tokB", Role.B, -82)),
            reachedMs = 60_004,
        )
        assertEquals(listOf(1, 2, 2), s.checkpoints.map { it.count })
        assertEquals(2, s.b.packets)
        assertEquals(-81.0, s.b.meanRssiDbm!!, 1e-9)
        assertEquals(3, s.observationCount)
    }
}
