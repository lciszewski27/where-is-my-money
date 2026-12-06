package dev.lciszewski27.whereismymoney.domain.util

import dev.lciszewski27.whereismymoney.domain.model.CurrencyInfo
import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.DebtType

/**
 * Builds the text shared through the "Remind" action on the person detail
 * screen: every unsettled debt as "how much — for what", grouped by who owes
 * whom, with per-currency totals.
 *
 * Pure Kotlin (no Android deps) so the wording and arithmetic are
 * unit-testable without a device.
 */
object ReminderMessage {

    fun build(personName: String, debts: List<Debt>): String {
        // The builder owns the "unsettled only" rule, so callers cannot pass
        // settled debts through by forgetting to filter.
        val open = debts.filter { !it.isSettled }
        val theyOwe = open.filter { it.type == DebtType.THEY_OWE_ME }
        val iOwe = open.filter { it.type == DebtType.I_OWE_THEM }

        return buildString {
            appendLine("📋 Where is my money?")
            appendLine()
            appendLine("Hi $personName,")
            appendLine()
            if (theyOwe.isEmpty() && iOwe.isEmpty()) {
                appendLine("Everything between us is settled — nothing outstanding. 🎉")
                return@buildString
            }
            appendLine("Here's the current balance between us:")
            appendLine()
            if (theyOwe.isNotEmpty()) {
                appendLine("You owe me:")
                theyOwe.forEach { debt ->
                    appendLine("• ${label(debt)} — ${MoneyFormatter.formatWithSymbol(debt.amountCents, debt.currency)}")
                }
                appendLine("Total: ${totalsLine(theyOwe)}")
                appendLine()
            }
            if (iOwe.isNotEmpty()) {
                appendLine("I owe you:")
                iOwe.forEach { debt ->
                    appendLine("• ${label(debt)} — ${MoneyFormatter.formatWithSymbol(debt.amountCents, debt.currency)}")
                }
                appendLine("Total: ${totalsLine(iOwe)}")
                appendLine()
            }
            if (theyOwe.isNotEmpty() && iOwe.isEmpty()) {
                appendLine("Could you settle up when you get a chance? Thanks! 😊")
            } else if (theyOwe.isEmpty() && iOwe.isNotEmpty()) {
                appendLine("Just keeping the ledger honest — I'll pay you back! 😊")
            } else {
                appendLine("Maybe we can offset these against each other. 😊")
            }
        }.trimEnd()
    }

    /** "how much for what": the description is the "what". */
    private fun label(debt: Debt): String =
        debt.description.trim().ifBlank { "(no description)" }

    /** Per-currency subtotals, e.g. "30.00$ + 12.00€". */
    private fun totalsLine(debts: List<Debt>): String =
        debts
            .groupBy { it.currency }
            .map { (currency, group) ->
                MoneyFormatter.formatWithSymbol(group.sumOf { it.amountCents }, currency)
            }
            .joinToString(" + ")
}
