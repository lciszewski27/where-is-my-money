package dev.lciszewski27.whereismymoney.ui.adddebt

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.lciszewski27.whereismymoney.data.local.preferences.UserPreferencesDataStore
import dev.lciszewski27.whereismymoney.domain.model.Debt
import dev.lciszewski27.whereismymoney.domain.model.DebtType
import dev.lciszewski27.whereismymoney.domain.model.Person
import dev.lciszewski27.whereismymoney.domain.repository.DebtRepository
import dev.lciszewski27.whereismymoney.domain.usecase.CurrencyConversionUseCase
import dev.lciszewski27.whereismymoney.domain.util.MoneyInput
import dev.lciszewski27.whereismymoney.domain.util.SplitCalculator
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AddDebtViewModel(
    private val repository: DebtRepository,
    private val preferences: UserPreferencesDataStore,
    private val currencyConversion: CurrencyConversionUseCase,
    private val editDebtId: String? = null,
    private val initialPersonId: String? = null,
    private val initialDebtType: dev.lciszewski27.whereismymoney.domain.model.DebtType? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(AddDebtUiState())
    val uiState: StateFlow<AddDebtUiState> = _uiState.asStateFlow()

    private val _dismiss = MutableSharedFlow<Unit>()
    val dismiss: SharedFlow<Unit> = _dismiss.asSharedFlow()

    init {
        // Re-evaluate the missing-rate warning when a rate is added or
        // removed elsewhere (e.g. the user fixes it in Settings).
        viewModelScope.launch {
            repository.observeExchangeRates().collect {
                _uiState.update { state ->
                    state.copy(
                        missingConversionRate = isRateMissing(
                            state.currency, state.conversionTargetCurrency
                        )
                    )
                }
            }
        }
        loadData()
        if (editDebtId != null) {
            viewModelScope.launch {
                loadDebtForEdit(editDebtId)
            }
        } else {
            // Apply initial values for new debt
            _uiState.update { state ->
                state.copy(debtType = initialDebtType ?: state.debtType)
            }

            if (initialPersonId != null) {
                viewModelScope.launch {
                    val person = repository.getPerson(initialPersonId)
                    if (person != null) {
                        _uiState.update { state ->
                            state.copy(
                                selectedPersonId = person.id,
                                selectedPersonName = person.name
                            )
                        }
                    }
                }
            }
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            val persons = repository.observePersons().first()
            val primaryCurrency = preferences.primaryCurrency.first()
            val categories = repository.observeCategories().first()
            val defaultTypeName = preferences.defaultDebtType.first()
            val defaultCategoryId = preferences.defaultCategoryId.first()
            val defaultType = try {
                DebtType.valueOf(defaultTypeName)
            } catch (e: IllegalArgumentException) {
                DebtType.THEY_OWE_ME
            }

            _uiState.update { state ->
                // User defaults only apply to new debts; edits keep stored values
                // (also avoids clobbering loadDebtForEdit, which runs concurrently).
                if (editDebtId != null) {
                    state.copy(
                        persons = persons,
                        categories = categories,
                        conversionTargetCurrency = primaryCurrency,
                        missingConversionRate = isRateMissing(
                            state.currency, primaryCurrency
                        )
                    )
                } else {
                    val resolvedType = initialDebtType ?: defaultType
                    val resolvedCategory =
                        if (categories.any { it.id == defaultCategoryId }) {
                            defaultCategoryId
                        } else state.selectedCategoryId
                    state.copy(
                        persons = persons,
                        currency = primaryCurrency,
                        categories = categories,
                        debtType = resolvedType,
                        selectedCategoryId = resolvedCategory,
                        conversionTargetCurrency = primaryCurrency
                    )
                }
            }
        }
    }

    private suspend fun loadDebtForEdit(debtId: String) {
        val debt = repository.getDebt(debtId) ?: return
        _uiState.update { state ->
            state.copy(
                isEditing = true,
                editDebtId = debt.id,
                selectedPersonId = debt.personId,
                amountCents = debt.amountCents,
                amountText = MoneyInput.formatCentsForInput(debt.amountCents, debt.currency),
                currency = debt.currency,
                debtType = debt.type,
                description = debt.description,
                dueDateMillis = debt.dueDateMillis,
                selectedCategoryId = debt.categoryId,
                missingConversionRate = isRateMissing(
                    debt.currency, state.conversionTargetCurrency
                )
            )
        }
    }

    /**
     * True when [currency] differs from the target the totals convert into
     * but no direct or inverse rate connects them — the case where aggregate
     * totals silently fall back to 1:1.
     */
    private fun isRateMissing(currency: String, target: String?): Boolean {
        if (target == null || currency == target) return false
        return currencyConversion.findRate(currency, target) == null
    }

    fun onEvent(event: AddDebtUiEvent) {
        when (event) {
            is AddDebtUiEvent.SelectPerson -> {
                _uiState.update { it.copy(selectedPersonId = event.personId, selectedPersonName = event.personName) }
            }
            is AddDebtUiEvent.SelectCategory -> {
                _uiState.update { it.copy(selectedCategoryId = event.categoryId) }
            }
            is AddDebtUiEvent.AmountChanged -> {
                val cleaned = event.text.filter { c -> c.isDigit() || c == ',' || c == '.' }
                _uiState.update { state ->
                    // Parse against the selected currency: the minor unit
                    // count differs (JPY has none), so "1000" is 1000 JPY
                    // but 100000 of a /100 currency.
                    state.copy(
                        amountText = cleaned,
                        amountCents = MoneyInput.parseInputToCents(cleaned, state.currency)
                    )
                }
            }
            is AddDebtUiEvent.CurrencyChanged -> {
                _uiState.update { state ->
                    // Re-parse: switching between zero-decimal and
                    // hundredths currencies changes what the digits mean.
                    state.copy(
                        currency = event.currency,
                        amountCents = MoneyInput.parseInputToCents(
                            state.amountText, event.currency
                        ),
                        missingConversionRate = isRateMissing(
                            event.currency, state.conversionTargetCurrency
                        )
                    )
                }
            }
            is AddDebtUiEvent.DebtTypeChanged -> {
                _uiState.update { it.copy(debtType = event.debtType) }
            }
            is AddDebtUiEvent.DescriptionChanged -> {
                _uiState.update { it.copy(description = event.description) }
            }
            is AddDebtUiEvent.SetDueDate -> {
                _uiState.update { it.copy(dueDateMillis = event.millis, showDatePicker = false) }
            }
            is AddDebtUiEvent.ToggleDatePicker -> {
                _uiState.update { it.copy(showDatePicker = !it.showDatePicker) }
            }
            is AddDebtUiEvent.ToggleNewPersonField -> {
                _uiState.update { it.copy(showNewPersonField = !it.showNewPersonField) }
            }
            is AddDebtUiEvent.NewPersonNameChanged -> {
                _uiState.update { it.copy(newPersonName = event.name) }
            }
            is AddDebtUiEvent.SaveDebt -> saveDebt()
            is AddDebtUiEvent.Dismiss -> viewModelScope.launch { _dismiss.emit(Unit) }
            is AddDebtUiEvent.ToggleSplitMode -> {
                _uiState.update { state ->
                    val enabling = !state.splitMode
                    state.copy(
                        splitMode = enabling,
                        // Pre-select the already chosen person when entering split mode.
                        splitPersonIds = if (enabling) {
                            state.selectedPersonId?.let { setOf(it) } ?: emptySet()
                        } else state.splitPersonIds
                    )
                }
            }
            is AddDebtUiEvent.ToggleSplitPerson -> {
                _uiState.update { state ->
                    val updated = if (event.personId in state.splitPersonIds) {
                        state.splitPersonIds - event.personId
                    } else {
                        state.splitPersonIds + event.personId
                    }
                    state.copy(splitPersonIds = updated)
                }
            }
        }
    }

    /**
     * Per-person shares for the current split selection, in selection order.
     * Used by the sheet preview and by [saveDebt].
     */
    fun currentSplitShares(): List<Pair<String, Long>> {
        val state = _uiState.value
        val ids = state.persons
            .filter { it.id in state.splitPersonIds }
            .map { it.id }
        val shares = SplitCalculator.equalShares(state.amountCents, ids.size)
        return ids.zip(shares)
    }

    private fun saveDebt() {
        // Persisting is asynchronous and the button stays tappable until the
        // state updates, so a double tap would otherwise insert the same debt
        // (or the same split group) twice and double-count the money.
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            try {
                val state = _uiState.value
                if (state.amountCents <= 0) return@launch

                // ── Group split: one debt per selected person ────────────
                if (state.splitMode && !state.isEditing) {
                    val shares = currentSplitShares()
                    if (shares.isEmpty()) return@launch
                    val now = System.currentTimeMillis()
                    val splitDebts = shares.mapNotNull { (personId, shareCents) ->
                        if (shareCents <= 0) {
                            null
                        } else {
                            Debt(
                                id = java.util.UUID.randomUUID().toString(),
                                personId = personId,
                                amountCents = shareCents,
                                currency = state.currency,
                                type = state.debtType,
                                description = state.description.trim(),
                                timestamp = now,
                                dueDateMillis = state.dueDateMillis,
                                isSettled = false,
                                categoryId = state.selectedCategoryId
                            )
                        }
                    }
                    if (splitDebts.isEmpty()) return@launch
                    // All-or-nothing: a failure mid-split must not leave a
                    // partial group of debts behind.
                    repository.insertDebtsAtomically(splitDebts)
                    _dismiss.emit(Unit)
                    return@launch
                }

                // An edit never creates a person, so only a brand-new debt needs
                // either a selected contact or a typed one.
                val existingToEdit = if (state.isEditing) repository.getDebt(state.editDebtId ?: "") else null
                if (!state.isEditing && state.selectedPersonId == null && state.newPersonName.isBlank()) {
                    return@launch
                }

                // A brand-new person is inserted together with their first
                // debt in one transaction below (see insertDebtsAtomically),
                // so a failed debt insert cannot orphan the person row.
                var newPerson: Person? = null
                val personId = when {
                    state.isEditing -> existingToEdit?.personId ?: return@launch
                    state.selectedPersonId != null -> state.selectedPersonId
                    else -> {
                        val created = Person(
                            id = java.util.UUID.randomUUID().toString(),
                            name = state.newPersonName.trim(),
                            colorSeed = System.currentTimeMillis(),
                            createdAt = System.currentTimeMillis()
                        )
                        newPerson = created
                        created.id
                    }
                }

                val debt = Debt(
                    id = state.editDebtId ?: java.util.UUID.randomUUID().toString(),
                    personId = personId,
                    amountCents = state.amountCents,
                    currency = state.currency,
                    type = state.debtType,
                    description = state.description.trim(),
                    timestamp = System.currentTimeMillis(),
                    dueDateMillis = state.dueDateMillis,
                    isSettled = false,
                    categoryId = state.selectedCategoryId
                )

                if (state.isEditing) {
                    // Keep the stored settlement state and creation timestamp:
                    // editing a settled debt must not silently reopen it, and
                    // rewriting the timestamp would move the debt into the
                    // current month in the stats trend chart.
                    repository.updateDebt(
                        debt.copy(
                            isSettled = existingToEdit?.isSettled ?: false,
                            timestamp = existingToEdit?.timestamp ?: debt.timestamp
                        )
                    )
                } else {
                    repository.insertDebtsAtomically(listOf(debt), newPerson)
                }

                _dismiss.emit(Unit)
            } finally {
                // Re-arm the button so a failed save can be retried; on the
                // success path the sheet is already dismissing.
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}