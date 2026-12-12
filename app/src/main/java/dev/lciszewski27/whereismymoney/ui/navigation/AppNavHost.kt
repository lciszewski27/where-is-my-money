package dev.lciszewski27.whereismymoney.ui.navigation

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lciszewski27.whereismymoney.WhereIsMyMoneyApp
import dev.lciszewski27.whereismymoney.ui.adddebt.AddDebtSheetContent
import dev.lciszewski27.whereismymoney.ui.adddebt.AddDebtViewModel
import dev.lciszewski27.whereismymoney.ui.dashboard.DashboardScreen
import dev.lciszewski27.whereismymoney.ui.dashboard.DashboardViewModel
import dev.lciszewski27.whereismymoney.ui.person.PersonDetailScreen
import dev.lciszewski27.whereismymoney.ui.person.PersonDetailUiEvent
import dev.lciszewski27.whereismymoney.ui.person.PersonDetailViewModel
import dev.lciszewski27.whereismymoney.ui.settings.SettingsScreen
import dev.lciszewski27.whereismymoney.ui.settings.SettingsUiEvent
import dev.lciszewski27.whereismymoney.ui.settings.SettingsViewModel
import dev.lciszewski27.whereismymoney.ui.stats.StatsScreen
import dev.lciszewski27.whereismymoney.ui.theme.LocalAnimationsEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val context = LocalContext.current
    val app = context.applicationContext as WhereIsMyMoneyApp
    val scope = rememberCoroutineScope()
    val animationsEnabled = LocalAnimationsEnabled.current

    // ── Shared Dashboard ViewModel ───────────────────────────────────
    val dashboardViewModel: DashboardViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return DashboardViewModel(
                    repository = app.repository,
                    preferences = app.preferences,
                    dashboardSummaryUseCase = app.getDashboardSummaryUseCase
                ) as T
            }
        }
    )
    val dashboardUiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()

    // ── Add Debt Bottom Sheet state ──────────────────────────────────
    // rememberSaveable: these drive an overlay holding unsaved input, so a
    // rotation must reopen the sheet rather than drop the form. The enums
    // are saveable by their name; the nonce stays in memory (a re-created VM
    // after process death is fresh anyway).
    var showAddDebtSheet by rememberSaveable { mutableStateOf(false) }
    var editingDebtId by rememberSaveable { mutableStateOf<String?>(null) }
    var initialPersonId by rememberSaveable { mutableStateOf<String?>(null) }
    var initialDebtType by rememberSaveable {
        mutableStateOf<dev.lciszewski27.whereismymoney.domain.model.DebtType?>(
            null
        )
    }
    // Bumped on every open so the AddDebt ViewModel is fresh each session.
    var sheetSessionId by remember { mutableIntStateOf(0) }
    fun openAddDebtSheet(
        editId: String?,
        personId: String?,
        type: dev.lciszewski27.whereismymoney.domain.model.DebtType?
    ) {
        editingDebtId = editId
        initialPersonId = personId
        initialDebtType = type
        sheetSessionId++
        showAddDebtSheet = true
    }

    // Collect navigation events
    LaunchedEffect(Unit) {
        dashboardViewModel.navigateToAddDebt.collect { params ->
            openAddDebtSheet(editId = null, personId = params?.first, type = params?.second)
        }
    }
    LaunchedEffect(Unit) {
        dashboardViewModel.navigateToPerson.collect { personId ->
            navController.navigate(Route.PersonDetail(personId))
        }
    }
    LaunchedEffect(Unit) {
        dashboardViewModel.navigateToSettings.collect {
            navController.navigate(Route.Settings)
        }
    }
    LaunchedEffect(Unit) {
        dashboardViewModel.navigateToStats.collect {
            navController.navigate(Route.Stats)
        }
    }
    // Contacts import outcome: a toast is enough, the list updates itself.
    LaunchedEffect(Unit) {
        dashboardViewModel.contactsImportResult.collect { result ->
            val message = when {
                result.added > 0 && result.skipped > 0 ->
                    "Added ${result.added} people, skipped ${result.skipped} already tracked"
                result.added > 0 -> "Added ${result.added} people from contacts"
                result.skipped > 0 -> "No new people — all ${result.skipped} were already tracked"
                else -> "No contacts with a name found"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // ── Add Debt ViewModel (only when sheet is shown) ────────────────
    val addDebtViewModel: AddDebtViewModel? = if (showAddDebtSheet) {
        // The key includes a per-open nonce: viewModel() here is Activity-scoped,
//        // so a deterministic key would hand back the previous session's VM with
//        // its half-filled form (and open the sheet pre-filled with the last
//        // amount, where a second Save silently duplicates the debt).
        viewModel(
            key = "add_debt_${editingDebtId ?: "new"}_${initialPersonId ?: "none"}_${initialDebtType ?: "none"}_$sheetSessionId",
            factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return AddDebtViewModel(
                        repository = app.repository,
                        preferences = app.preferences,
                        currencyConversion = app.currencyConversion,
                        editDebtId = editingDebtId,
                        initialPersonId = initialPersonId,
                        initialDebtType = initialDebtType
                    ) as T
                }
            }
        )
    } else null

    // Modal Bottom Sheet for Add/Edit Debt
    if (showAddDebtSheet && addDebtViewModel != null) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        )
        val addDebtUiState by addDebtViewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) {
            addDebtViewModel.dismiss.collect {
                sheetState.hide()
                showAddDebtSheet = false
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showAddDebtSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.extraLarge
        ) {
            AddDebtSheetContent(
                uiState = addDebtUiState,
                onEvent = { addDebtViewModel.onEvent(it) }
            )
        }
    }

    // ── Backup/Export launchers ──────────────────────────────────────
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                // An unwritable URI or full disk must not crash the activity;
                // the restore screen has no error state, so fail quietly.
                runCatching { app.backupService.exportToUri(context, uri) }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                // Malformed JSON or an unreadable document throws inside the
                // decoder — keep that off the main-thread crash path.
                runCatching {
                    val json =
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                    if (json != null) {
                        app.backupService.importFromJson(json)
                    }
                }.onFailure {
                    // A rejected backup silently doing nothing is worse than
                    // the raw exception; tell the user the import failed.
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            context,
                            "Import failed: ${it.message ?: "invalid backup file"}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    // ── Navigation Host ──────────────────────────────────────────────
    // Captured here: NavHost transition lambdas are not composable, so
    // MaterialTheme.motionScheme (a @Composable getter) cannot be read
    // inside them.
    val motionScheme = MaterialTheme.motionScheme
    NavHost(
        navController = navController,
        startDestination = Route.Dashboard,
        modifier = modifier.fillMaxSize(),
        enterTransition = {
            if (animationsEnabled) {
                slideInHorizontally(
                    animationSpec = motionScheme.defaultSpatialSpec()
                ) { it } + fadeIn(animationSpec = motionScheme.defaultEffectsSpec())
            } else EnterTransition.None
        },
        exitTransition = {
            if (animationsEnabled) {
                slideOutHorizontally(
                    animationSpec = motionScheme.defaultSpatialSpec()
                ) { -it / 3 } + fadeOut(animationSpec = motionScheme.defaultEffectsSpec())
            } else ExitTransition.None
        },
        popEnterTransition = {
            if (animationsEnabled) {
                slideInHorizontally(
                    animationSpec = motionScheme.defaultSpatialSpec()
                ) { -it / 3 } + fadeIn(animationSpec = motionScheme.defaultEffectsSpec())
            } else EnterTransition.None
        },
        popExitTransition = {
            if (animationsEnabled) {
                slideOutHorizontally(
                    animationSpec = motionScheme.defaultSpatialSpec()
                ) { it } + fadeOut(animationSpec = motionScheme.defaultEffectsSpec())
            } else ExitTransition.None
        }
    ) {
        composable<Route.Dashboard> {
            DashboardScreen(
                uiState = dashboardUiState,
                onEvent = { dashboardViewModel.onEvent(it) }
            )
        }

        composable<Route.PersonDetail> { backStackEntry ->
            val route = backStackEntry.toRoute<Route.PersonDetail>()
            val personDetailViewModel: PersonDetailViewModel = viewModel(
                key = "person_${route.personId}",
                factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return PersonDetailViewModel(
                            personId = route.personId,
                            repository = app.repository,
                            getPersonDetail = app.getPersonDetailUseCase,
                            preferences = app.preferences
                        ) as T
                    }
                }
            )
            val personDetailUiState by personDetailViewModel.uiState.collectAsStateWithLifecycle()

            // Handle share intent for reminders
            LaunchedEffect(Unit) {
                personDetailViewModel.shareIntent.collect { message ->
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Send Reminder"))
                }
            }

            LaunchedEffect(Unit) {
                personDetailViewModel.navigateBack.collect {
                    navController.popBackStack()
                }
            }

            LaunchedEffect(Unit) {
                personDetailViewModel.navigateToAddDebt.collect { personId ->
                    openAddDebtSheet(editId = null, personId = personId, type = null)
                }
            }

            LaunchedEffect(Unit) {
                personDetailViewModel.navigateToEditDebt.collect { debtId ->
                    openAddDebtSheet(editId = debtId, personId = null, type = null)
                }
            }

            PersonDetailScreen(
                uiState = personDetailUiState,
                onEvent = { event ->
                    when (event) {
                        PersonDetailUiEvent.NavigateBack -> navController.popBackStack()
                        else -> personDetailViewModel.onEvent(event)
                    }
                }
            )
        }

        composable<Route.Settings> {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return SettingsViewModel(
                            preferences = app.preferences,
                            currencyConversion = app.currencyConversion,
                            repository = app.repository
                        ) as T
                    }
                }
            )
            val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

            SettingsScreen(
                uiState = settingsUiState,
                onEvent = { event ->
                    when (event) {
                        SettingsUiEvent.NavigateBack -> navController.popBackStack()
                        SettingsUiEvent.ExportBackup -> {
                            exportLauncher.launch("whereismymoney_backup.json")
                        }

                        SettingsUiEvent.ImportBackup -> {
                            importLauncher.launch(arrayOf("application/json"))
                        }

                        else -> settingsViewModel.onEvent(event)
                    }
                }
            )
        }

        composable<Route.Stats> {
            StatsScreen(
                onNavigateBack = { navController.popBackStack() },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}