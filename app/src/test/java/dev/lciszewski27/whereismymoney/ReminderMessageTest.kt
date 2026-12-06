package dev.lciszewski27.whereismymoney

import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.DebtType
import dev.lciszewski27.whereismymoney.domain.util.ReminderMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the reminder wording: each open debt appears as "how much — for
 * what", grouped by who owes whom, with per-currency totals.
 */
class ReminderMessageTest {

    private fun debt(
        amount: Long,
        currency: String,
        type: DebtType,
        description: String = ""
    ) = Debt(
        id = "d",
        personId = "p",
        amountCents = amount,
        currency = currency,
        type = type,
        description = description,
        timestamp = 0L,
        dueDateMillis = null,
        isSettled = false
    )

    @Test
    fun listsAmountAndDescriptionForEachDebt() {
        val message = ReminderMessage.build(
            "Alice",
            listOf(debt(25000, "USD", DebtType.THEY_OWE_ME, "Dinner"))
        )
        assertTrue(message.contains("Dinner"))
        assertTrue(message.contains("250.00$"))
        assertTrue(message.contains("You owe me:"))
    }

    @Test
    fun groupsByDirectionAndTotalsPerCurrency() {
        val message = ReminderMessage.build(
            "Alice",
            listOf(
                debt(25000, "USD", DebtType.THEY_OWE_ME, "Dinner"),
                debt(5000, "USD", DebtType.THEY_OWE_ME, "Coffee"),
                debt(10000, "EUR", DebtType.THEY_OWE_ME, "Books")
            )
        )
        assertTrue(message.contains("Total: 300.00$ + 100.00€"))
    }

    @Test
    fun separateSectionsForOwedAndOwing() {
        val message = ReminderMessage.build(
            "Alice",
            listOf(
                debt(20000, "USD", DebtType.THEY_OWE_ME, "Dinner"),
                debt(8000, "USD", DebtType.I_OWE_THEM, "Taxi")
            )
        )
        assertTrue(message.contains("You owe me:"))
        assertTrue(message.contains("I owe you:"))
        assertTrue(message.contains("80.00$"))
        // Order: what they owe first.
        assertTrue(message.indexOf("You owe me:") < message.indexOf("I owe you:"))
    }

    @Test
    fun blankDescriptionGetsPlaceholder() {
        val message = ReminderMessage.build(
            "Alice",
            listOf(debt(1000, "USD", DebtType.THEY_OWE_ME, "  "))
        )
        assertFalse(message.contains("— 10.00$") && !message.contains("(no description)"))
        assertTrue(message.contains("(no description)"))
    }

    @Test
    fun emptyListMeansSettled() {
        val message = ReminderMessage.build("Alice", emptyList())
        assertTrue(message.contains("settled"))
        assertFalse(message.contains("You owe me:"))
    }

    @Test
    fun settledDebtsAreExcludedByCaller() {
        // The ViewModel filters settled debts; this pins that the builder
        // itself also drops them, so the two layers cannot disagree.
        val message = ReminderMessage.build(
            "Alice",
            listOf(debt(25000, "USD", DebtType.THEY_OWE_ME, "Dinner").copy(isSettled = true))
        )
        assertTrue(message.contains("settled"))
    }
}
