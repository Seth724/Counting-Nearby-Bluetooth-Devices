package com.group4.blecount.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.random.Random

class ExperimentRulesTest {

    @Test
    fun fifteenSecondGapBetweenScans() {
        assertEquals(0, ExperimentRules.remainingGapMs(nowMs = 100_000, lastScanActivityMs = null))
        assertEquals(15_000, ExperimentRules.remainingGapMs(nowMs = 100_000, lastScanActivityMs = 100_000))
        assertEquals(5_000, ExperimentRules.remainingGapMs(nowMs = 110_000, lastScanActivityMs = 100_000))
        assertEquals(0, ExperimentRules.remainingGapMs(nowMs = 115_000, lastScanActivityMs = 100_000))
        // phone rebooted: stored time is "in the future" of the new clock
        assertEquals(0, ExperimentRules.remainingGapMs(nowMs = 5_000, lastScanActivityMs = 100_000))
    }

    @Test
    fun formalRunNeedsBothAdvertisersConfirmed() {
        assertNotNull(ExperimentRules.startBlocker(RunType.FORMAL, advAConfirmed = true, advBConfirmed = false, gapRemainingMs = 0))
        assertNull(ExperimentRules.startBlocker(RunType.FORMAL, advAConfirmed = true, advBConfirmed = true, gapRemainingMs = 0))
        // practice runs may use one (or zero) advertisers
        assertNull(ExperimentRules.startBlocker(RunType.PRACTICE, advAConfirmed = true, advBConfirmed = false, gapRemainingMs = 0))
    }

    @Test
    fun gapBlocksStart() {
        val msg = ExperimentRules.startBlocker(RunType.PRACTICE, true, true, gapRemainingMs = 4_200)
        assertNotNull(msg)
        assertTrue(msg!!.contains("5 s"))
    }

    @Test
    fun scheduleCoversEveryConditionExactlyOnce() {
        val keys = FormalSchedule.slots.map { ConditionKey(it.scanMode, it.distanceM, it.repetition) }
        assertEquals(18, keys.size)
        assertEquals(18, keys.toSet().size)
        for (mode in ScanModeOption.entries) for (d in ExperimentRules.DISTANCES_M) for (r in ExperimentRules.REPETITIONS) {
            assertTrue("missing $mode $d m rep $r", ConditionKey(mode, d, r) in keys)
        }
        assertEquals((1..18).toList(), FormalSchedule.slots.map { it.slot })
    }

    @Test
    fun repetitionsAppearInOrderInSchedule() {
        val seen = mutableMapOf<Pair<ScanModeOption, Int>, Int>()
        for (slot in FormalSchedule.slots) {
            val key = slot.scanMode to slot.distanceM
            val expected = (seen[key] ?: 0) + 1
            assertEquals("slot ${slot.slot}", expected, slot.repetition)
            seen[key] = expected
        }
    }

    @Test
    fun nextSlotSkipsCompletedConditions() {
        val first = FormalSchedule.slots[0]
        val second = FormalSchedule.slots[1]
        assertEquals(first, FormalSchedule.nextSlot(emptySet()))
        val done = setOf(ConditionKey(first.scanMode, first.distanceM, first.repetition))
        assertEquals(second, FormalSchedule.nextSlot(done))
        val all = FormalSchedule.slots.map { ConditionKey(it.scanMode, it.distanceM, it.repetition) }.toSet()
        assertNull(FormalSchedule.nextSlot(all))
    }

    @Test
    fun runIdsAreReadableAndDifferForRetriesInSameSecond() {
        val now = ZonedDateTime.of(2026, 11, 23, 14, 32, 5, 0, ZoneOffset.ofHoursMinutes(5, 30))
        val rnd = Random(1)
        val id1 = RunIds.newRunId(now, rnd)
        val id2 = RunIds.newRunId(now, rnd)
        assertTrue(id1.startsWith("R20261123-143205-"))
        assertTrue(id1 != id2)
        assertEquals("2026-11-23T14:32:05+05:30", RunIds.localTimestamp(now))
    }
}
