package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.ApplicationsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShortFormControlScreen
import com.example.ui.theme.FocusGuardTheme
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.viewmodel.FocusGuardViewModel

object FocusGuardRoutes {
    const val ROUTE_DASHBOARD = "dashboard"
    const val ROUTE_APPLICATIONS = "applications"
    const val ROUTE_SHORT_FORM = "short_form"
    const val ROUTE_ANALYTICS = "analytics"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_DIAGNOSTICS = "diagnostics"
}

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TopLevelDestinations = listOf(
    NavDestinationItem(
        route = FocusGuardRoutes.ROUTE_DASHBOARD,
        label = "Home",
        selectedIcon = Icons.Filled.Dashboard,
        unselectedIcon = Icons.Outlined.Dashboard
    ),
    NavDestinationItem(
        route = FocusGuardRoutes.ROUTE_APPLICATIONS,
        label = "Apps",
        selectedIcon = Icons.Filled.Apps,
        unselectedIcon = Icons.Outlined.Apps
    ),
    NavDestinationItem(
        route = FocusGuardRoutes.ROUTE_SHORT_FORM,
        label = "Shorts",
        selectedIcon = Icons.Filled.PlayCircle,
        unselectedIcon = Icons.Outlined.PlayCircle
    ),
    NavDestinationItem(
        route = FocusGuardRoutes.ROUTE_ANALYTICS,
        label = "Analytics",
        selectedIcon = Icons.Filled.BarChart,
        unselectedIcon = Icons.Outlined.BarChart
    ),
    NavDestinationItem(
        route = FocusGuardRoutes.ROUTE_SETTINGS,
        label = "Settings",
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings
    )
)

class MainActivity : ComponentActivity() {

    private val viewModel: FocusGuardViewModel by viewModels {
        FocusGuardViewModel.Factory((application as FocusGuardApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val permissionManager = (application as FocusGuardApplication).container.permissionManager

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshSystemState()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(Unit) {
                viewModel.snackbarMessages.collect { message ->
                    snackbarHostState.showSnackbar(message)
                }
            }

            FocusGuardTheme(themeMode = uiState.settings.themeMode) {
                if (!uiState.settings.onboardingCompleted) {
                    OnboardingScreen(
                        permissionStatus = uiState.permissionStatus,
                        onOpenUsageAccess = {
                            runCatching { startActivity(permissionManager.createUsageAccessIntent()) }
                        },
                        onOpenAccessibilitySettings = {
                            runCatching { startActivity(permissionManager.createAccessibilitySettingsIntent()) }
                        },
                        onOpenNotificationSettings = {
                            runCatching { startActivity(permissionManager.createNotificationSettingsIntent()) }
                        },
                        onRefreshPermissions = viewModel::refreshSystemState,
                        onCompleteOnboarding = viewModel::completeOnboarding
                    )
                } else {
                    FocusGuardAppShell(
                        viewModel = viewModel,
                        snackbarHostState = snackbarHostState,
                        onOpenUsageAccess = {
                            runCatching { startActivity(permissionManager.createUsageAccessIntent()) }
                        },
                        onOpenAccessibilitySettings = {
                            runCatching { startActivity(permissionManager.createAccessibilitySettingsIntent()) }
                        },
                        onOpenNotificationSettings = {
                            runCatching { startActivity(permissionManager.createNotificationSettingsIntent()) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusGuardAppShell(
    viewModel: FocusGuardViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenUsageAccess: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: FocusGuardRoutes.ROUTE_DASHBOARD
    val semantic = LocalFocusGuardColors.current

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = semantic.cardSurface,
                        tonalElevation = 0.dp
                    ) {
                        TopLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route ||
                                (currentRoute == FocusGuardRoutes.ROUTE_DIAGNOSTICS && dest.route == FocusGuardRoutes.ROUTE_SETTINGS)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = semantic.emerald,
                                    selectedTextColor = semantic.emerald,
                                    indicatorColor = semantic.emeraldContainer,
                                    unselectedIconColor = semantic.textSecondary,
                                    unselectedTextColor = semantic.textSecondary
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = semantic.cardSurface
                    ) {
                        TopLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route ||
                                (currentRoute == FocusGuardRoutes.ROUTE_DIAGNOSTICS && dest.route == FocusGuardRoutes.ROUTE_SETTINGS)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = semantic.emerald,
                                    selectedTextColor = semantic.emerald,
                                    indicatorColor = semantic.emeraldContainer,
                                    unselectedIconColor = semantic.textSecondary,
                                    unselectedTextColor = semantic.textSecondary
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = FocusGuardRoutes.ROUTE_DASHBOARD
                    ) {
                        composable(FocusGuardRoutes.ROUTE_DASHBOARD) {
                            DashboardScreen(
                                uiState = uiState,
                                onRefresh = viewModel::refreshSystemState,
                                onOpenPermissions = { navigateTopLevel(FocusGuardRoutes.ROUTE_SETTINGS) },
                                onOpenApplications = { navigateTopLevel(FocusGuardRoutes.ROUTE_APPLICATIONS) },
                                onOpenShortForm = { navigateTopLevel(FocusGuardRoutes.ROUTE_SHORT_FORM) }
                            )
                        }
                        composable(FocusGuardRoutes.ROUTE_APPLICATIONS) {
                            ApplicationsScreen(
                                uiState = uiState,
                                onSearchChanged = viewModel::onSearchQueryChanged,
                                onFilterChanged = viewModel::onFilterModeChanged,
                                onSortChanged = viewModel::onSortModeChanged,
                                onUpdateAppLimit = viewModel::updateAppLimit,
                                onResetAppLimit = viewModel::resetAppLimitToDefault,
                                onToggleExempt = viewModel::toggleAppExempt
                            )
                        }
                        composable(FocusGuardRoutes.ROUTE_SHORT_FORM) {
                            ShortFormControlScreen(
                                uiState = uiState,
                                onToggleStrictMode = viewModel::setStrictMode
                            )
                        }
                        composable(FocusGuardRoutes.ROUTE_ANALYTICS) {
                            AnalyticsScreen(uiState = uiState)
                        }
                        composable(FocusGuardRoutes.ROUTE_SETTINGS) {
                            SettingsScreen(
                                uiState = uiState,
                                onUpdateDefaultDailyLimit = viewModel::updateDefaultDailyLimit,
                                onUpdateReminderInterval = viewModel::updateReminderInterval,
                                onUpdateShortFormLimit = viewModel::updateShortFormSessionLimit,
                                onUpdateMandatoryBreak = viewModel::updateMandatoryBreak,
                                onToggleStrictMode = viewModel::setStrictMode,
                                onToggleAppExempt = viewModel::toggleAppExempt,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetNotificationPrefs = viewModel::setNotificationPrefs,
                                onOpenApplications = { navigateTopLevel(FocusGuardRoutes.ROUTE_APPLICATIONS) },
                                onOpenUsageAccess = onOpenUsageAccess,
                                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                                onOpenNotificationSettings = onOpenNotificationSettings,
                                onToggleDeveloperTestMode = viewModel::setDeveloperTestMode,
                                onOpenDiagnostics = {
                                    navController.navigate(FocusGuardRoutes.ROUTE_DIAGNOSTICS) {
                                        launchSingleTop = true
                                    }
                                }
                            )
                        }
                        composable(FocusGuardRoutes.ROUTE_DIAGNOSTICS) {
                            DiagnosticsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onRefresh = viewModel::refreshSystemState,
                                onToggleDeveloperTestMode = viewModel::setDeveloperTestMode,
                                onClearTrace = viewModel::clearDiagnosticTrace
                            )
                        }
                    }
                }
            }
        }
    }
}
