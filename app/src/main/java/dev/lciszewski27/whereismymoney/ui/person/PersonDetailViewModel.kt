package dev.lciszewski27.whereismymoney.ui.person

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lciszewski27.whereismymoney.data.local.preferences.UserPreferencesDataStore
import dev.lciszewski27.whereismymoney.domain.repository.DebtRepository
import dev.lciszewski27.whereismymoney.domain.usecase.GetPersonDetailUseCase
import dev.lciszewski27.whereismymoney.domain.util.ReminderMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PersonDetailViewModel(
    private val personId: String,
    private val repository: DebtRepository,
    private val getPersonDetail: GetPersonDetailUseCase,
    private val preferences: UserPreferencesDataStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(PersonDetailUiState())
    val uiState: StateFlow<PersonDetailUiState> = _uiState.asStateFlow()

    private val _navigateBack = MutableSharedFlow<Unit>()
    val navigateBack: SharedFlow<Unit> = _navigateBack.asSharedFlow()

    private val _navigateToAddDebt = MutableSharedFlow<String>()
    val navigateToAddDebt: SharedFlow<String> = _navigateToAddDebt.asSharedFlow()

    private val _navigateToEditDebt = MutableSharedFlow<String>()
    val navigateToEditDebt: SharedFlow<String> = _navigateToEditDebt.asSharedFlow()

    private val _shareIntent = MutableSharedFlow<String>()
    val shareIntent: SharedFlow<String> = _shareIntent.asSharedFlow()

    /**
     * Serializes settlement operations: a second tap while a settle/partial/
     * undo is still running queues behind it and then no-ops in the
     * repository (the debt is already in the target state) instead of
     * recording a duplicate payment.
     */
    private val settlementMutex = Mutex()

    init {
        observePerson()
    }

    private fun observePerson() {
        viewModelScope.launch {
            combine(
                preferences.primaryCurrency,
                preferences.confirmBeforeSettle
            ) { currency, confirm -> currency to confirm }
                .flatMapLatest { (currency, confirm) ->
                    getPersonDetail(personId, currency).map { it to confirm }
                }
                .collect { (data, confirm) ->
                    _uiState.update { state ->
                        state.copy(
                            person = data.person,
                            debts = data.debts,
                            payments = data.payments,
                            netCents = data.netCents,
                            netCurrency = data.netCurrency,
                            unconvertedNetCentsByCurrency = data.unconvertedNetCentsByCurrency,
                            confirmBeforeSettle = confirm,
                            isLoading = false
                        )
                    }
                }
        }
    }

    fun onEvent(event: PersonDetailUiEvent) {
        when (event) {
            is PersonDetailUiEvent.NavigateBack -> {
                viewModelScope.launch { _navigateBack.emit(Unit) }
            }

            is PersonDetailUiEvent.SettleAll -> {
                viewModelScope.launch {
                    settlementMutex.withLock {
                        // One repository call: settling every debt and writing
                        // its SETTLE_ALL payment happen in a single Room
                        // transaction (previously two separate steps that a
                        // failure could split apart).
                        repository.settleAllForPerson(personId)
                    }
                }
            }

            is PersonDetailUiEvent.SendReminder -> {
                val state = _uiState.value
                val person = state.person ?: return
                // Every open debt goes into the message as "how much — for
                // what", grouped by direction and totaled per currency.
                // Settled debts are excluded inside the builder.
                val message = ReminderMessage.build(person.name, state.debts)
                viewModelScope.launch {
                    _shareIntent.emit(message)
                }
            }

            is PersonDetailUiEvent.DeleteDebt -> {
                viewModelScope.launch {
                    repository.deleteDebt(event.debtId)
                }
            }

            is PersonDetailUiEvent.SettleDebt -> {
                viewModelScope.launch {
                    settlementMutex.withLock {
                        repository.settleDebt(event.debtId)
                    }
                }
            }

            is PersonDetailUiEvent.UndoSettlement -> {
                viewModelScope.launch {
                    settlementMutex.withLock {
                        // Reverses the settlement payment and reopens the
                        // debt — the old toggle only flipped the flag back,
                        // leaving the payment in the ledger, so re-settling
                        // recorded it a second time.
                        repository.undoSettlement(event.debtId)
                    }
                }
            }

            is PersonDetailUiEvent.ReversePayment -> {
                viewModelScope.launch {
                    settlementMutex.withLock {
                        repository.reversePayment(event.paymentId)
                    }
                }
            }

            is PersonDetailUiEvent.AddDebt -> {
                viewModelScope.launch {
                    _navigateToAddDebt.emit(personId)
                }
            }

            is PersonDetailUiEvent.DeletePerson -> {
                viewModelScope.launch {
                    repository.deletePerson(personId)
                    _navigateBack.emit(Unit)
                }
            }

            is PersonDetailUiEvent.PartialSettle -> {
                viewModelScope.launch {
                    settlementMutex.withLock {
                        // One transactional repository call: settle original +
                        // PARTIAL payment + linked remainder debt, or nothing.
                        // An amount covering the debt settles it in full.
                        repository.makePartialPayment(event.debtId, event.amountCents)
                    }
                }
            }

            is PersonDetailUiEvent.UpdatePerson -> {
                viewModelScope.launch {
                    val person = repository.getPerson(personId) ?: return@launch
                    // updatePerson, not insertPerson: a REPLACE insert would
                    // delete the person row and cascade-wipe their debts and
                    // payment history just to rename them.
                    repository.updatePerson(
                        person.copy(
                            name = event.name,
                            colorSeed = event.colorSeed
                        )
                    )
                }
            }

            is PersonDetailUiEvent.EditDebt -> {
                viewModelScope.launch {
                    _navigateToEditDebt.emit(event.debtId)
                }
            }
        }
    }
}