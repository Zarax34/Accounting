package com.agon.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.agon.app.data.K
import com.agon.app.data.ReportBuilder
import com.agon.app.ui.screens.AccountsScreen
import com.agon.app.ui.screens.ApprovalsScreen
import com.agon.app.ui.screens.AuditScreen
import com.agon.app.ui.screens.CashCountScreen
import com.agon.app.ui.screens.CustodyFormScreen
import com.agon.app.ui.screens.CustodyScreen
import com.agon.app.ui.screens.CustodySettleScreen
import com.agon.app.ui.screens.DashboardScreen
import com.agon.app.ui.screens.DebtFormScreen
import com.agon.app.ui.screens.DebtsScreen
import com.agon.app.ui.screens.LockScreen
import com.agon.app.ui.screens.LoginScreen
import com.agon.app.ui.screens.ManualEntryScreen
import com.agon.app.ui.screens.MoreScreen
import com.agon.app.ui.screens.ReportViewerScreen
import com.agon.app.ui.screens.ReportsScreen
import com.agon.app.ui.screens.SplashScreen
import com.agon.app.ui.screens.UserEditScreen
import com.agon.app.ui.screens.UserNewScreen
import com.agon.app.ui.screens.UsersScreen
import com.agon.app.ui.screens.VoucherFormScreen
import com.agon.app.ui.screens.VouchersScreen
import com.agon.app.ui.theme.AgonAppTheme
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.viewmodel.AuthStage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            AgonAppTheme {
                AppRoot()
            }
        }
    }
}

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val session by vm.session.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> vm.onAppBackground()
                Lifecycle.Event.ON_START -> vm.onAppForeground()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                session.stage == AuthStage.LOADING -> SplashScreen()
                session.stage != AuthStage.ACTIVE -> LoginScreen(vm, session)
                session.locked -> LockScreen(vm)
                else -> MainScaffold(vm)
            }
        }
    }
}

@Composable
fun MainScaffold(vm: AppViewModel) {
    val navController = rememberNavController()
    val session by vm.session.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val debts by vm.debts.collectAsStateWithLifecycle()
    val counts by vm.cashCounts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route ?: "dashboard"
    val topLevel = listOf("dashboard", "vouchers/{tab}", "approvals", "reports", "more")
    val showBottom = route in topLevel
    val user = session.user ?: return
    val pendingCount = vouchers.count { it.status == K.PENDING_APPROVAL } + custodies.count { it.status == K.PENDING_APPROVAL } +
        debts.count { it.status == K.PENDING_APPROVAL } + counts.count { it.status == K.PENDING_APPROVAL }

    LaunchedEffect(Unit) {
        vm.events.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = { if (showBottom) AppBottomBar(route, navController, pendingCount) },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            NavHost(navController = navController, startDestination = "dashboard") {
                composable("dashboard") { DashboardScreen(vm, user, navController) }
                composable(
                    "vouchers/{tab}",
                    arguments = listOf(navArgument("tab") { type = NavType.StringType; defaultValue = "receipt" }),
                ) { entry ->
                    VouchersScreen(vm, user, navController, entry.arguments?.getString("tab") ?: "receipt")
                }
                composable(
                    "voucher_form/{type}/{id}",
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("id") { type = NavType.StringType },
                    ),
                ) { entry ->
                    VoucherFormScreen(vm, user, navController, entry.arguments?.getString("type") ?: K.RECEIPT, entry.arguments?.getString("id") ?: "new")
                }
                composable("approvals") { ApprovalsScreen(vm, user, navController) }
                composable("custody") { CustodyScreen(vm, user, navController) }
                composable(
                    "custody_form/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "new" }),
                ) { entry -> CustodyFormScreen(vm, user, navController, entry.arguments?.getString("id") ?: "new") }
                composable(
                    "custody_settle/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry -> CustodySettleScreen(vm, user, navController, entry.arguments?.getString("id") ?: "") }
                composable("debts") { DebtsScreen(vm, user, navController) }
                composable(
                    "debt_form/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "new" }),
                ) { entry -> DebtFormScreen(vm, user, navController, entry.arguments?.getString("id") ?: "new") }
                composable("accounts") { AccountsScreen(vm, user, navController) }
                composable(
                    "manual_entry/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "new" }),
                ) { entry -> ManualEntryScreen(vm, user, navController, entry.arguments?.getString("id") ?: "new") }
                composable("reports") { ReportsScreen(vm, user, navController) }
                composable(
                    "report/{type}?accountId={accountId}",
                    arguments = listOf(
                        navArgument("type") { type = NavType.StringType },
                        navArgument("accountId") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    ReportViewerScreen(
                        vm, user, navController,
                        entry.arguments?.getString("type") ?: ReportBuilder.DAILY_CASH,
                        entry.arguments?.getString("accountId") ?: "",
                    )
                }
                composable("cashcount") { CashCountScreen(vm, user, navController) }
                composable("users") { UsersScreen(vm, user, navController) }
                composable(
                    "user_edit/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry -> UserEditScreen(vm, user, navController, entry.arguments?.getString("id") ?: "") }
                composable("user_new") { UserNewScreen(vm, user, navController) }
                composable("audit") { AuditScreen(vm, user, navController) }
                composable("more") { MoreScreen(vm, user, navController) }
            }
        }
    }
}

@Composable
private fun AppBottomBar(route: String, nav: NavHostController, pendingCount: Int) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        fun go(target: String) {
            nav.navigate(target) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        NavigationBarItem(
            selected = route == "dashboard",
            onClick = { go("dashboard") },
            icon = { Icon(Icons.Outlined.Dashboard, contentDescription = "الرئيسية") },
            label = { Text("الرئيسية") },
        )
        NavigationBarItem(
            selected = route == "vouchers/{tab}",
            onClick = { go("vouchers/receipt") },
            icon = { Icon(Icons.Outlined.ReceiptLong, contentDescription = "السندات") },
            label = { Text("السندات") },
        )
        NavigationBarItem(
            selected = route == "approvals",
            onClick = { go("approvals") },
            icon = {
                BadgedBox(badge = { if (pendingCount > 0) Badge { Text("$pendingCount") } }) {
                    Icon(Icons.Outlined.FactCheck, contentDescription = "الاعتمادات")
                }
            },
            label = { Text("الاعتمادات") },
        )
        NavigationBarItem(
            selected = route == "reports",
            onClick = { go("reports") },
            icon = { Icon(Icons.Outlined.Assessment, contentDescription = "التقارير") },
            label = { Text("التقارير") },
        )
        NavigationBarItem(
            selected = route == "more",
            onClick = { go("more") },
            icon = { Icon(Icons.Outlined.MoreHoriz, contentDescription = "المزيد") },
            label = { Text("المزيد") },
        )
    }
}
