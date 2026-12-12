package dev.lciszewski27.whereismymoney.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.lciszewski27.whereismymoney.BuildConfig
import dev.lciszewski27.whereismymoney.ui.theme.LocalAnimationsEnabled
import dev.lciszewski27.whereismymoney.ui.settings.components.SettingsMenuItem
import dev.lciszewski27.whereismymoney.ui.settings.pages.AppearanceSettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.BackupSettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.CategoriesSettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.AboutSettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.CurrencySettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.ExchangeRatesSettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.GeneralSettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.pages.LicensesSettingsPage
import dev.lciszewski27.whereismymoney.ui.theme.WhereIsMyMoneyTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onEvent: (SettingsUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val motionScheme = MaterialTheme.motionScheme
    // Enum is not natively saveable; persist its name so a rotation stays
    // on the page the user was viewing instead of snapping back to MAIN.
    var currentPage by rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.Saver(
            save = { it.name },
            restore = { name ->
                SettingsPage.entries.firstOrNull { it.name == name } ?: SettingsPage.MAIN
            }
        )
    ) { mutableStateOf(SettingsPage.MAIN) }

    BackHandler(enabled = currentPage != SettingsPage.MAIN) {
        currentPage = SettingsPage.MAIN
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    // Title itself slides/fades on page change (M3 Expressive
                    // motion: shared-axis style transitions).
                    AnimatedContent(
                        targetState = currentPage,
                        transitionSpec = {
                            if (animationsEnabled) {
                                val forward = targetState.ordinal >= initialState.ordinal
                                (fadeIn(motionScheme.defaultEffectsSpec()) +
                                        slideInVertically(motionScheme.defaultSpatialSpec()) { if (forward) it / 4 else -it / 4 })
                                    .togetherWith(
                                        fadeOut(motionScheme.defaultEffectsSpec()) +
                                                slideOutVertically(motionScheme.defaultSpatialSpec()) { if (forward) -it / 4 else it / 4 }
                                    )
                            } else {
                                fadeIn() togetherWith fadeOut()
                            }
                        },
                        label = "settings_title_transition"
                    ) { page ->
                        Text(
                            text = when (page) {
                                SettingsPage.MAIN -> "Settings"
                                SettingsPage.GENERAL -> "General"
                                SettingsPage.APPEARANCE -> "Appearance"
                                SettingsPage.CURRENCY -> "Currency"
                                SettingsPage.EXCHANGE_RATES -> "Exchange Rates"
                                SettingsPage.BACKUP -> "Backup & Data"
                                SettingsPage.ABOUT -> "About"
                                SettingsPage.CATEGORIES -> "Categories"
                                SettingsPage.LICENSES -> "Open Source Licenses"
                            },
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (currentPage == SettingsPage.MAIN) {
                                onEvent(SettingsUiEvent.NavigateBack)
                            } else {
                                currentPage = SettingsPage.MAIN
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                if (animationsEnabled) {
                    // Shared-axis: sub-pages slide in from the bottom toward
                    // the top when drilling down, back the other way when
                    // popping — with a quick spring, not a slow crossfade.
                    val forward = targetState.ordinal > initialState.ordinal
                    (fadeIn(motionScheme.slowSpatialSpec()) +
                            slideInVertically(motionScheme.slowSpatialSpec()) {
                                if (forward) it / 6 else -it / 6
                            })
                        .togetherWith(
                            fadeOut(motionScheme.slowSpatialSpec())
                        )
                } else {
                    fadeIn() togetherWith fadeOut()
                }
            },
            label = "settings_page_transition"
        ) { page ->
            if (page == SettingsPage.LICENSES) {
                // Licenses page is self-scrolling (LibrariesContainer) —
                // render outside the scrollable Column to avoid infinite height crash
                LicensesSettingsPage(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                ) {
                    when (page) {
                        SettingsPage.MAIN -> MainSettingsPage(onNavigate = { currentPage = it })
                        SettingsPage.GENERAL -> GeneralSettingsPage(uiState, onEvent)
                        SettingsPage.APPEARANCE -> AppearanceSettingsPage(uiState, onEvent)
                        SettingsPage.CURRENCY -> CurrencySettingsPage(uiState, onEvent)
                        SettingsPage.EXCHANGE_RATES -> ExchangeRatesSettingsPage(uiState, onEvent)
                        SettingsPage.BACKUP -> BackupSettingsPage(onEvent)
                        SettingsPage.ABOUT -> AboutSettingsPage(onEvent, onNavigate = { currentPage = it })
                        SettingsPage.CATEGORIES -> CategoriesSettingsPage()
                        SettingsPage.LICENSES -> {} // handled above
                    }
                }
            }
        }
    }
}

@Composable
private fun MainSettingsPage(onNavigate: (SettingsPage) -> Unit) {
    val groupedSettings = remember {
        listOf(
            SettingsGroup(
                items = listOf(
                    SettingsItem(
                        "General",
                        "Defaults, sorting, and confirmations",
                        Icons.Filled.Tune,
                        SettingsPage.GENERAL
                    ),
                    SettingsItem(
                        "Categories",
                        "Manage debt categories",
                        Icons.Filled.Category,
                        SettingsPage.CATEGORIES
                    ),
                    SettingsItem(
                        "Appearance",
                        "Theme, colors, and animations",
                        Icons.Filled.Palette,
                        SettingsPage.APPEARANCE
                    )
                )
            ),
            SettingsGroup(
                items = listOf(
                    SettingsItem(
                        "Currency",
                        "Change primary currency",
                        Icons.Filled.Payments,
                        SettingsPage.CURRENCY
                    ),
                    SettingsItem(
                        "Exchange Rates",
                        "Set custom conversion rates",
                        Icons.Filled.CurrencyExchange,
                        SettingsPage.EXCHANGE_RATES
                    ),
                )
            ),
            SettingsGroup(
                items = listOf(
                    SettingsItem(
                        "Backup & Data",
                        "Export or import your data",
                        Icons.Filled.Backup,
                        SettingsPage.BACKUP
                    ),
                    SettingsItem(
                        "About",
                        "App info and contributor",
                        Icons.Filled.Favorite,
                        SettingsPage.ABOUT
                    )
                )
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        groupedSettings.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                group.items.forEachIndexed { index, item ->
                    SettingsMenuItem(
                        title = item.title,
                        icon = item.icon,
                        subtitle = item.subtitle,
                        onClick = { onNavigate(item.page) },
                        index = index,
                        count = group.items.size
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Where is my money? v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsPreview() {
    WhereIsMyMoneyTheme {
        SettingsScreen(
            uiState = SettingsUiState(
                primaryCurrency = "USD",
                dynamicColorEnabled = true,
                darkThemeMode = ThemeMode.AUTO
            ),
            onEvent = {}
        )
    }
}
