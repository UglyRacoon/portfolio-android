package ru.portfolio.app.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.portfolio.app.data.db.PortfolioEntity
import ru.portfolio.app.di.AppContainer
import ru.portfolio.app.ui.components.AppIcons
import ru.portfolio.app.ui.home.HomeScreen
import ru.portfolio.app.ui.home.HomeViewModel
import ru.portfolio.app.ui.assets.AssetsScreen
import ru.portfolio.app.ui.assets.AssetsViewModel
import ru.portfolio.app.ui.calendar.CalendarScreen
import ru.portfolio.app.ui.calendar.CalendarViewModel
import ru.portfolio.app.ui.analytics.AnalyticsScreen
import ru.portfolio.app.ui.analytics.AnalyticsViewModel
import ru.portfolio.app.ui.instrument.InstrumentScreen
import ru.portfolio.app.ui.instrument.InstrumentViewModel
import ru.portfolio.app.ui.goal.GoalScreen
import ru.portfolio.app.ui.goal.GoalViewModel
import ru.portfolio.app.ui.common.rememberViewModel
import ru.portfolio.app.ui.operations.OperationsScreen
import ru.portfolio.app.ui.operations.OperationsViewModel
import ru.portfolio.app.ui.operations.AddOperationScreen
import ru.portfolio.app.ui.operations.AddOperationViewModel
import ru.portfolio.app.ui.portfolios.PortfoliosScreen
import ru.portfolio.app.ui.portfolios.PortfoliosViewModel
import ru.portfolio.app.ui.importer.ImportPickScreen
import ru.portfolio.app.ui.importer.ImportViewModel
import ru.portfolio.app.ui.settings.SettingsScreen
import ru.portfolio.app.ui.settings.SettingsViewModel
import ru.portfolio.app.ui.components.DenseRow
import ru.portfolio.app.ui.components.Hairline
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.components.SectionHeader
import ru.portfolio.app.ui.components.StaleBadge
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNav(container: AppContainer) {
    val homeVm: HomeViewModel = viewModel(factory = HomeViewModel.factory(container))
    val state by homeVm.state.collectAsState()

    val backStack = rememberSaveable(saver = RouteStackSaver) {
        mutableStateListOf<Route>(Route.Home)
    }
    val current: Route = backStack.last()

    var showSwitcher by rememberSaveable { mutableStateOf(false) }
    var showActions by rememberSaveable { mutableStateOf(false) }

    val navigate: (Route) -> Unit = { target ->
        if (target.isTopLevel) {
            backStack.clear()
            backStack.add(Route.Home)
            if (target != Route.Home) backStack.add(target)
        } else if (backStack.last() != target) {
            backStack.add(target)
        }
    }
    val goBack: () -> Unit = {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    BackHandler(enabled = backStack.size > 1) { goBack() }

    // Возврат на главный экран пересчитывает показатели.
    LaunchedEffect(current) {
        if (current == Route.Home) homeVm.refresh()
    }

    val activeTitle = when {
        (state.activePortfolioId ?: 0L) <= 0L -> "Все портфели"
        else -> state.portfolios.firstOrNull { it.id == state.activePortfolioId }?.name ?: "Портфель"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        topBar = {
            if (current == Route.Home) {
                MainTopBar(
                    title = activeTitle,
                    syncing = state.syncing,
                    asOf = state.summary?.asOf?.let {
                        java.time.Instant.ofEpochMilli(it)
                            .atZone(java.time.ZoneId.of("Europe/Moscow"))
                            .toLocalDate()
                    },
                    onSwitcher = { showSwitcher = true },
                    onSync = { container.sync.requestRefresh() },
                )
            } else if (!current.isTopLevel) {
                DetailTopBar(title = current.title, onBack = goBack)
            }
        },
        bottomBar = {
            if (current.isTopLevel) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    mainTabs.forEach { (route, label) ->
                        val selected = current == route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigate(route) },
                            icon = { Icon(tabIcon(route), contentDescription = null) },
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        letterSpacing = 0.sp,
                                    ),
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        },
        floatingActionButton = {},
    ) { padding ->
        val activePid = state.activePortfolioId?.takeIf { it > 0L }
        val pid = activePid ?: state.portfolios.firstOrNull()?.id ?: 0L
        val filterKey = activePid?.toString() ?: "all"
        when (current) {
            Route.Home -> HomeScreen(
                state = state,
                onRangeSelected = homeVm::setRange,
                onRetry = homeVm::refresh,
                onNavigate = navigate,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 88.dp,
                ),
            )

            Route.Assets -> {
                val vm = rememberViewModel(key = "assets-$filterKey") { AssetsViewModel(activePid, container.analytics, container.portfolios, container.db) }
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    AssetsScreen(
                        vm = vm,
                        onOpenInstrument = { navigate(Route.Instrument(it)) },
                        onOpenJournal = { navigate(Route.Journal) },
                        modifier = Modifier.padding(padding),
                    )
                }
            }

            Route.Calendar -> {
                val vm = rememberViewModel(key = "calendar-$filterKey") { CalendarViewModel(activePid, container.analytics) }
                CalendarScreen(vm = vm, modifier = Modifier.padding(padding))
            }

            Route.Analytics -> {
                val vm = rememberViewModel(key = "analytics-$filterKey") {
                    AnalyticsViewModel(activePid, container.analytics, container.market)
                }
                AnalyticsScreen(vm = vm, modifier = Modifier.padding(padding))
            }

            Route.More -> MoreScreen(
                summary = state.summary,
                portfolioName = activeTitle,
                onNavigate = navigate,
                modifier = Modifier.padding(padding),
            )

            is Route.Instrument -> {
                val vm = rememberViewModel(key = "instrument-${current.id}-$pid") {
                    InstrumentViewModel(
                        instrumentId = current.id,
                        portfolioId = pid,
                        db = container.db,
                        portfolios = container.portfolios,
                        analytics = container.analytics,
                    )
                }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    InstrumentScreen(vm = vm, onBack = goBack)
                }
            }

            Route.Goal -> {
                val vm = rememberViewModel(key = "goal-$pid") {
                    GoalViewModel(pid, container.portfolios, container.analytics)
                }
                GoalScreen(vm = vm, modifier = Modifier.padding(padding))
            }

            Route.Journal -> {
                val vm = rememberViewModel(key = "journal-$pid") {
                    OperationsViewModel(container.portfolios, container.settings)
                }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    OperationsScreen(onAdd = { navigate(Route.AddOperation) }, vm = vm)
                }
            }

            Route.AddOperation -> {
                val vm = rememberViewModel(key = "add-op-$pid") {
                    AddOperationViewModel(container.portfolios, container.market, container.settings)
                }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    AddOperationScreen(onClose = goBack, vm = vm)
                }
            }

            Route.Portfolios -> {
                val vm = rememberViewModel(key = "portfolios") {
                    PortfoliosViewModel(container.portfolios, container.settings)
                }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    PortfoliosScreen(vm = vm)
                }
            }

            Route.Import -> {
                val vm = rememberViewModel(key = "import-$pid") {
                    ImportViewModel(container.importer, container.portfolios)
                }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    ImportPickScreen(onClose = goBack, vm = vm)
                }
            }

            Route.Settings -> {
                val vm = rememberViewModel(key = "settings") {
                    SettingsViewModel(container.settings, container.portfolios)
                }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    SettingsScreen(vm = vm)
                }
            }

            else -> PlaceholderScreen(
                title = current.title,
                description = "Экран будет добавлен в следующих порциях.",
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (showSwitcher) {
        PortfolioSwitcherSheet(
            portfolios = state.portfolios,
            activeId = state.activePortfolioId,
            onSelect = { id ->
                homeVm.selectPortfolio(id)
                showSwitcher = false
            },
            onManage = {
                showSwitcher = false
                navigate(Route.Portfolios)
            },
            onDismiss = { showSwitcher = false },
        )
    }

    if (showActions) {
        QuickActionsSheet(
            onAction = { route ->
                showActions = false
                navigate(route)
            },
            onDismiss = { showActions = false },
        )
    }
}

private fun tabIcon(route: Route): ImageVector = when (route) {
    Route.Home -> AppIcons.HomeTab
    Route.Analytics -> AppIcons.Chart
    Route.Calendar -> AppIcons.Calendar
    Route.Assets -> AppIcons.Wallet
    Route.More -> AppIcons.Person
    else -> AppIcons.More
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    title: String,
    syncing: Boolean,
    asOf: java.time.LocalDate?,
    onSwitcher: () -> Unit,
    onSync: () -> Unit,
) {
    TopAppBar(
        title = {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSwitcher)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = AppIcons.ChevronDown,
                    contentDescription = "Выбрать портфель",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        actions = {
            IconButton(onClick = onSync, enabled = !syncing) {
                if (syncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(AppIcons.Refresh, contentDescription = "Обновить данные")
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(AppIcons.Back, contentDescription = "Назад")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PortfolioSwitcherSheet(
    portfolios: List<PortfolioEntity>,
    activeId: Long?,
    onSelect: (Long?) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Портфель",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DenseRow(
                title = "Все портфели",
                subtitle = "Сводный расчёт по всем счетам",
                trailing = {
                    if (activeId == null) Icon(Icons.Filled.Check, contentDescription = "Выбрано")
                },
                onClick = { onSelect(null) },
            )
            portfolios.forEach { p ->
                Hairline()
                DenseRow(
                    title = p.name,
                    subtitle = "",
                    trailing = {
                        if (activeId == p.id) Icon(Icons.Filled.Check, contentDescription = "Выбрано")
                    },
                    onClick = { onSelect(p.id) },
                )
            }
            Hairline()
            DenseRow(
                title = "Управление портфелями",
                subtitle = "",
                trailing = {},
                onClick = onManage,
            )
            Spacer(Modifier.navigationBarsPadding().padding(bottom = 16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickActionsSheet(
    onAction: (Route) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Быстрые действия",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DenseRow(
                title = "Импорт",
                subtitle = "Отчёт брокера или файл с операциями",
                trailing = {},
                onClick = { onAction(Route.Import) },
            )
            Hairline()
            DenseRow(
                title = "Добавить операцию",
                subtitle = "Покупка, продажа, выплата, пополнение",
                trailing = {},
                onClick = { onAction(Route.AddOperation) },
            )
            Hairline()
            DenseRow(
                title = "Цель",
                subtitle = "Капитал или пассивный доход",
                trailing = {},
                onClick = { onAction(Route.Goal) },
            )
            Hairline()
            DenseRow(
                title = "Журнал",
                subtitle = "Все операции",
                trailing = {},
                onClick = { onAction(Route.Journal) },
            )
            Spacer(Modifier.navigationBarsPadding().padding(bottom = 16.dp))
        }
    }
}

@Composable
private fun PlaceholderScreen(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class ProfileItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val route: Route,
)

@Composable
private fun MoreScreen(    summary: ru.portfolio.app.domain.model.PortfolioSummary?,
    portfolioName: String,
    onNavigate: (Route) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        ProfileItem(AppIcons.Wallet, "Портфели", "Счета и брокеры", Route.Portfolios),
        ProfileItem(AppIcons.Import, "Импорт отчётов", "XLSX, PDF, HTML и CSV", Route.Import),
        ProfileItem(AppIcons.Chart, "Журнал операций", "Все сделки и выплаты", Route.Journal),
        ProfileItem(AppIcons.Calendar, "Цель", "Капитал и пассивный доход", Route.Goal),
        ProfileItem(AppIcons.Settings, "Настройки", "Тема, налог, обновление", Route.Settings),
    )
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "Профиль",
                style = AppType.NumberL,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
            )
        }
        item {
            PortfolioCard {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Р",
                            style = AppType.NumberL,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            portfolioName,
                            style = AppType.Title,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Личный портфель",
                            style = AppType.BodyDense,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (summary != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                formatMoney(summary.valueMinor),
                                style = AppType.NumberDense,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                summary.profitPct?.let { formatPercent(it, signed = true) } ?: "—",
                                style = AppType.Label,
                                color = if ((summary.profit.totalMinor) >= 0) {
                                    MaterialTheme.portfolio.gain
                                } else {
                                    MaterialTheme.portfolio.loss
                                },
                            )
                        }
                    }
                }
            }
        }
        item { SectionHeader("Управление") }
        item {
            PortfolioCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                items.forEachIndexed { index, item ->
                    if (index > 0) Hairline(Modifier.padding(start = 58.dp))              
                    DenseRow(                                                             
                        title = item.title,
                        subtitle = item.subtitle,
                        leading = {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(                                                 
                                    item.icon,                                        
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        trailing = {
                            Icon(
                                AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = { onNavigate(item.route) },                              
                        showDivider = false,
                    )
                }
            }
        }
        item {
            Text(
                "Данные обновляются с Московской биржи. Импортированные отчёты остаются на устройстве.",
                style = AppType.Caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
    }
}
