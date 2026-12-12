package dev.lciszewski27.whereismymoney.domain.model

/**
 * Domain model for a person/contact.
 */
data class Person(
    val id: String,
    val name: String,
    val colorSeed: Long,
    val createdAt: Long,
    /**
     * Net balance in [currency], computed ONLY from debts that could be
     * converted into [currency]. Debts in currencies with no exchange rate
     * are excluded (never converted 1:1) and reported in
     * [unconvertedCurrencies] instead, so a zero balance here does not by
     * itself mean "settled" when [unconvertedCurrencies] is non-empty.
     */
    val balanceCents: Long = 0L,
    val currency: String = "",
    /** Currencies of this person's active debts that have no rate into [currency]. */
    val unconvertedCurrencies: List<String> = emptyList()
) {
    companion object {
        /** User-facing "create a new contact" placeholder. */
        val EMPTY = Person(
            id = "",
            name = "",
            colorSeed = 0L,
            createdAt = 0L
        )
    }
}