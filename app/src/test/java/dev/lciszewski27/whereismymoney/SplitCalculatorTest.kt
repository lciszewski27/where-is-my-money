package dev.lciszewski27.whereismymoney

import dev.lciszewski27.whereismymoney.domain.util.SplitCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitCalculatorTest {

    // ── Equal shares ──────────────────────────────────────────────────

    @Test
    fun equalShares_remainderCentsGoToFirstParticipants() {
        // 10.00 split 3 ways: 334 + 333 + 333, sum exact.
        val shares = SplitCalculator.equalShares(1000L, 3)
        assertEquals(listOf(334L, 333L, 333L), shares)
        assertEquals(1000L, shares.sum())
    }

    @Test
    fun equalShares_singleCentRemainder() {
        // 1 cent among 3 people: only the first gets it, nobody goes negative.
        assertEquals(listOf(1L, 0L, 0L), SplitCalculator.equalShares(1L, 3))
        assertEquals(listOf(1L, 1L, 0L), SplitCalculator.equalShares(2L, 3))
    }

    @Test
    fun equalShares_morePeopleThanCents_sumsExactly() {
        val shares = SplitCalculator.equalShares(5L, 7)
        assertEquals(7, shares.size)
        assertEquals(5L, shares.sum())
        assertTrue(shares.all { it == 0L || it == 1L })
    }

    // ── Weighted shares ───────────────────────────────────────────────

    @Test
    fun weightedShares_proportionalSplit() {
        // 90.00 split 2:1:1 -> 45 / 22.50 / 22.50 exactly.
        assertEquals(
            listOf(4500L, 2250L, 2250L),
            SplitCalculator.weightedShares(9000L, listOf(2, 1, 1))
        )
    }

    @Test
    fun weightedShares_remainderGoesToLargestFraction() {
        // 100 cents split 1:2:3 (W=6): floors 16/33/50, remainders 4/2/0
        // (of 600) -> the leftover cent goes to the first participant.
        val shares = SplitCalculator.weightedShares(100L, listOf(1, 2, 3))
        assertEquals(listOf(17L, 33L, 50L), shares)
        assertEquals(100L, shares.sum())
    }

    @Test
    fun weightedShares_zeroWeightGetsNothing() {
        val shares = SplitCalculator.weightedShares(101L, listOf(1, 0, 1))
        assertEquals(listOf(51L, 0L, 50L), shares)
        assertEquals(101L, shares.sum())
    }

    @Test
    fun weightedShares_tiesBrokenByOrder() {
        // Equal weights, one leftover cent: first participant wins it,
        // matching equalShares behaviour.
        assertEquals(
            SplitCalculator.equalShares(1000L, 3),
            SplitCalculator.weightedShares(1000L, listOf(1, 1, 1))
        )
    }

    @Test
    fun weightedShares_alwaysSumsToTotal() {
        val cases = listOf(
            1L to listOf(1, 1, 1, 1, 1),
            99991L to listOf(3, 7, 11, 13),
            123456L to listOf(1, 2, 3, 4, 5, 6, 7, 8, 9),
            7L to listOf(5, 5)
        )
        for ((total, weights) in cases) {
            val shares = SplitCalculator.weightedShares(total, weights)
            assertEquals("weights=$weights total=$total", total, shares.sum())
            assertEquals(weights.size, shares.size)
        }
    }

    @Test
    fun weightedShares_invalidInput_returnsEmpty() {
        assertTrue(SplitCalculator.weightedShares(0L, listOf(1, 1)).isEmpty())
        assertTrue(SplitCalculator.weightedShares(-100L, listOf(1, 1)).isEmpty())
        assertTrue(SplitCalculator.weightedShares(100L, emptyList()).isEmpty())
        assertTrue(SplitCalculator.weightedShares(100L, listOf(0, 0)).isEmpty())
        assertTrue(SplitCalculator.weightedShares(100L, listOf(1, -1)).isEmpty())
    }

    @Test
    fun equalShares_matchesWeightedWithUnitWeights() {
        for ((total, count) in listOf(1000L to 3, 5L to 7, 9999L to 4)) {
            assertEquals(
                SplitCalculator.equalShares(total, count),
                SplitCalculator.weightedShares(total, List(count) { 1 })
            )
        }
    }
}
