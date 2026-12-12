package dev.lciszewski27.whereismymoney.ui.person

import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.Payment
import dev.lciszewski27.whereismymoney.domain.model.Person
import dev.lciszewski27.whereismymoney.domain.usecase.PersonDetailData

/**
 * Immutable UI state for the Person Detail screen.
 */
data class PersonDetailUiState(
    val person: Person? = null,
    val debts: List<Debt> = emptyList(),
    val payments: List<Payment> = emptyList(),
    val netCents: Long = 0L,
    val netCurrency: String = "PLN",
    /** Active amounts with no exchange rate into [netCurrency], per currency (signed minor units). */
    val unconvertedNetCentsByCurrency: Map<String, Long> = emptyMap(),
    val confirmBeforeSettle: Boolean = true,
    val isLoading: Boolean = true
)

sealed interface PersonDetailUiEvent {
    data object NavigateBack : PersonDetailUiEvent
    data object SettleAll : PersonDetailUiEvent
    data object SendReminder : PersonDetailUiEvent
    data class DeleteDebt(val debtId: String) : PersonDetailUiEvent
    /** Fully settle an active debt (records a FULL payment atomically). */
    data class SettleDebt(val debtId: String) : PersonDetailUiEvent
    /** Undo a settlement: reverses the debt's latest payment and reopens it. */
    data class UndoSettlement(val debtId: String) : PersonDetailUiEvent
    /** Reverse one specific payment from the ledger (restores its amount as outstanding). */
    data class ReversePayment(val paymentId: String) : PersonDetailUiEvent
    data object AddDebt : PersonDetailUiEvent
    data object DeletePerson : PersonDetailUiEvent
    data class PartialSettle(val debtId: String, val amountCents: Long) : PersonDetailUiEvent
    data class UpdatePerson(val name: String, val colorSeed: Long) : PersonDetailUiEvent
    data class EditDebt(val debtId: String) : PersonDetailUiEvent
}
