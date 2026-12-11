package com.batchledger.app.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.batchledger.app.core.Money
import com.batchledger.app.notification.Notifier
import com.batchledger.app.ui.batches.BatchRosterScreen
import com.batchledger.app.ui.batches.BatchesScreen
import com.batchledger.app.ui.collect.CollectSheet
import com.batchledger.app.ui.collect.CollectViewModel
import com.batchledger.app.ui.collect.QuickCollectSheet
import com.batchledger.app.ui.collect.QuickSearchViewModel
import com.batchledger.app.ui.dashboard.DashboardScreen
import com.batchledger.app.ui.dues.DuesScreen
import com.batchledger.app.ui.expenses.ExpensesScreen
import com.batchledger.app.ui.navigation.AppActions
import com.batchledger.app.ui.navigation.BatchRosterRoute
import com.batchledger.app.ui.navigation.BatchesRoute
import com.batchledger.app.ui.navigation.DashboardRoute
import com.batchledger.app.ui.navigation.DuesRoute
import com.batchledger.app.ui.navigation.ExpensesRoute
import com.batchledger.app.ui.navigation.LocalAppActions
import com.batchledger.app.ui.navigation.ReportsRoute
import com.batchledger.app.ui.navigation.SettingsRoute
import com.batchledger.app.ui.navigation.SmsInboxRoute
import com.batchledger.app.ui.navigation.StudentEditRoute
import com.batchledger.app.ui.navigation.StudentRoute
import com.batchledger.app.ui.onboarding.OnboardingScreen
import com.batchledger.app.ui.reports.ReportsScreen
import com.batchledger.app.ui.settings.SettingsScreen
import com.batchledger.app.ui.sms.SmsInboxScreen
import com.batchledger.app.ui.student.StudentEditScreen
import com.batchledger.app.ui.student.StudentProfileScreen
import com.batchledger.app.ui.theme.BatchLedgerTheme
import com.batchledger.app.ui.theme.Finance
import com.batchledger.app.ui.transaction.TransactionDetailSheet
import com.batchledger.app.ui.transaction.TransactionDetailViewModel
import kotlinx.coroutines.launch
import kotlin.reflect.KClass

private data class TopLevel(val route: Any, val type: KClass<*>, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val TOP_LEVEL = listOf(
    TopLevel(DashboardRoute, DashboardRoute::class, "Dashboard", Icons.Filled.SpaceDashboard, Icons.Outlined.SpaceDashboard),
    TopLevel(BatchesRoute, BatchesRoute::class, "Batches", Icons.Filled.Groups, Icons.Outlined.Groups),
    TopLevel(SmsInboxRoute, SmsInboxRoute::class, "SMS Inbox", Icons.Filled.Sms, Icons.Outlined.Sms),
    TopLevel(ExpensesRoute, ExpensesRoute::class, "Expenses", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
)

@Composable
fun AppRoot(main: MainViewModel, intent: Intent?, onIntentConsumed: () -> Unit) {
    val settings by main.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    BatchLedgerTheme(s.themeMode) {
        if (!s.onboardingDone) {
            OnboardingScreen(onDone = main::finishOnboarding)
        } else {
            MainScaffold(main, intent, onIntentConsumed)
        }
    }
}

private fun NavHostController.navigateTop(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun MainScaffold(main: MainViewModel, intent: Intent?, onIntentConsumed: () -> Unit) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val needsReview by main.needsReviewCount.collectAsStateWithLifecycle()

    val collectVm: CollectViewModel = hiltViewModel()
    val quickVm: QuickSearchViewModel = hiltViewModel()
    val txVm: TransactionDetailViewModel = hiltViewModel()

    var quickOpen by rememberSaveable { mutableStateOf(false) }
    var collectFor by rememberSaveable { mutableStateOf<String?>(null) }
    var txOpen by rememberSaveable { mutableStateOf<String?>(null) }

    val actions = remember {
        AppActions(
            openQuickCollect = { quickVm.query.value = ""; quickOpen = true },
            collect = { id, preset -> collectVm.load(id, preset); collectFor = id },
            openTransaction = { txOpen = it },
            message = { text, label, onAction ->
                scope.launch {
                    val r = snackbar.showSnackbar(text, label, withDismissAction = label == null, duration = if (label != null) SnackbarDuration.Long else SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) onAction?.invoke()
                }
            },
        )
    }

    // Deep links from notifications.
    LaunchedEffect(intent) {
        val i = intent ?: return@LaunchedEffect
        i.getStringExtra(Notifier.EXTRA_OPEN_STUDENT)?.let { nav.navigate(StudentRoute(it)) }
        if (i.hasExtra(Notifier.EXTRA_OPEN_SMS_INBOX)) nav.navigateTop(SmsInboxRoute)
        onIntentConsumed()
    }

    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val isTopLevel = TOP_LEVEL.any { t -> destination?.hierarchy?.any { it.hasRoute(t.type) } == true }

    CompositionLocalProvider(LocalAppActions provides actions) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                AnimatedVisibility(isTopLevel, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                    NavigationBar {
                        TOP_LEVEL.forEach { t ->
                            val selected = destination?.hierarchy?.any { it.hasRoute(t.type) } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { nav.navigateTop(t.route) },
                                icon = {
                                    if (t.route == SmsInboxRoute && needsReview > 0) {
                                        BadgedBox(badge = { Badge(containerColor = Finance.partial.content) { Text(needsReview.toString()) } }) {
                                            Icon(if (selected) t.selected else t.unselected, null)
                                        }
                                    } else {
                                        Icon(if (selected) t.selected else t.unselected, null)
                                    }
                                },
                                label = { Text(t.label, maxLines = 1) },
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (isTopLevel) {
                    ExtendedFloatingActionButton(
                        onClick = actions.openQuickCollect,
                        icon = { Icon(Icons.Filled.TouchApp, null) },
                        text = { Text("Quick collect") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                NavHost(nav, startDestination = DashboardRoute) {
                    composable<DashboardRoute> {
                        DashboardScreen(
                            onOpenDues = { nav.navigate(DuesRoute()) },
                            onOpenSmsInbox = { nav.navigateTop(SmsInboxRoute) },
                            onOpenReports = { nav.navigate(ReportsRoute) },
                            onOpenSettings = { nav.navigate(SettingsRoute) },
                        )
                    }
                    composable<BatchesRoute> {
                        BatchesScreen(onOpenBatch = { nav.navigate(BatchRosterRoute(it)) })
                    }
                    composable<SmsInboxRoute> {
                        SmsInboxScreen(onOpenStudent = { nav.navigate(StudentRoute(it)) })
                    }
                    composable<ExpensesRoute> {
                        ExpensesScreen(onOpenReports = { nav.navigate(ReportsRoute) })
                    }
                    composable<BatchRosterRoute> {
                        BatchRosterScreen(
                            onBack = { nav.popBackStack() },
                            onOpenStudent = { nav.navigate(StudentRoute(it)) },
                            onAddStudent = { batchId -> nav.navigate(StudentEditRoute(batchId = batchId)) },
                            onOpenDues = { batchId -> nav.navigate(DuesRoute(batchId)) },
                        )
                    }
                    composable<StudentRoute> {
                        StudentProfileScreen(
                            onBack = { nav.popBackStack() },
                            onEdit = { id -> nav.navigate(StudentEditRoute(studentId = id)) },
                        )
                    }
                    composable<StudentEditRoute> {
                        StudentEditScreen(
                            onBack = { nav.popBackStack() },
                            onSaved = { id, isNew ->
                                if (isNew) {
                                    nav.navigate(StudentRoute(id)) { popUpTo<StudentEditRoute> { inclusive = true } }
                                } else {
                                    nav.popBackStack()
                                }
                            },
                        )
                    }
                    composable<DuesRoute> {
                        DuesScreen(onBack = { nav.popBackStack() }, onOpenStudent = { nav.navigate(StudentRoute(it)) })
                    }
                    composable<ReportsRoute> { ReportsScreen(onBack = { nav.popBackStack() }) }
                    composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }

        if (quickOpen) {
            QuickCollectSheet(
                vm = quickVm,
                onDismiss = { quickOpen = false },
                onPick = { id -> quickOpen = false; actions.collect(id, null) },
            )
        }
        collectFor?.let {
            CollectSheet(
                vm = collectVm,
                onDismiss = { collectFor = null },
                onCollected = { tx ->
                    collectFor = null
                    actions.message("${Money.format(tx.amountPaisa)} collected · ${tx.receiptNo}", "View") { txOpen = tx.id }
                },
            )
        }
        txOpen?.let { id ->
            TransactionDetailSheet(
                vm = txVm,
                transactionId = id,
                onDismiss = { txOpen = null },
                onOpenStudent = { sid -> nav.navigate(StudentRoute(sid)) },
            )
        }
    }
}
