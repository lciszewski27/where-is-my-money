package dev.lciszewski27.whereismymoney.domain.util

/**
 * Pure helpers for splitting one expense across people, in minor units.
 *
 * Shares always sum back exactly to the total: the division is done with
 * integer arithmetic (largest-remainder method), so no cent is created or
 * lost to rounding — leftover minor units go to the participants with the
 * largest fractional remainders, ties broken by order.
 */
object SplitCalculator {

    /**
     * Split [totalCents] equally across [participantCount] people.
     * Returns per-person shares in order; empty when count <= 0 or total <= 0.
     */
    fun equalShares(totalCents: Long, participantCount: Int): List<Long> {
        if (participantCount <= 0 || totalCents <= 0) return emptyList()
        return weightedShares(totalCents, List(participantCount) { 1 })
    }

    /**
     * Split [totalCents] proportionally to [weights] (zero weight = no share).
     * Returns shares in the same order as [weights], summing exactly to
     * [totalCents]; empty when the total is not positive, there are no
     * weights, or every weight is non-positive.
     */
    fun weightedShares(totalCents: Long, weights: List<Int>): List<Long> {
        if (weights.isEmpty() || totalCents <= 0) return emptyList()
        if (weights.any { it < 0 }) return emptyList()
        val totalWeight = weights.sum()
        if (totalWeight <= 0) return emptyList()

        // Integer largest-remainder: share_i = floor(total * w_i / W), then
        // hand the remaining units to the largest (total * w_i) mod W.
        val numerators = weights.map { totalCents * it }
        val shares = numerators.map { it / totalWeight }.toMutableList()
        var leftover = (totalCents - shares.sum()).toInt()
        if (leftover > 0) {
            val byRemainder = weights.indices.sortedWith(
                compareByDescending<Int> { numerators[it] % totalWeight }.thenBy { it }
            )
            var i = 0
            while (leftover > 0) {
                // Zero-weight participants have remainder 0 and must never
                // receive a leftover unit ahead of a weighted participant;
                // skipping them is safe because leftover < weights.size and
                // there is always at least one positive weight.
                val idx = byRemainder[i % byRemainder.size]
                if (weights[idx] > 0) {
                    shares[idx] += 1
                    leftover--
                }
                i++
            }
        }
        return shares
    }
}
