package com.fleettrack.manager.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fleettrack.manager.core.AppContainer
import com.fleettrack.manager.ui.components.LoadingBox
import com.fleettrack.manager.ui.screens.AlertsScreen
import com.fleettrack.manager.ui.screens.ChatScreen
import com.fleettrack.manager.ui.screens.CommandsScreen
import com.fleettrack.manager.ui.screens.DocumentsScreen
import com.fleettrack.manager.ui.screens.DriversScreen
import com.fleettrack.manager.ui.screens.ExpensesScreen
import com.fleettrack.manager.ui.screens.FuelScreen
import com.fleettrack.manager.ui.screens.GeofencesScreen
import com.fleettrack.manager.ui.screens.GroupsScreen
import com.fleettrack.manager.ui.screens.HistoryScreen
import com.fleettrack.manager.ui.screens.HomeScreen
import com.fleettrack.manager.ui.screens.LoginScreen
import com.fleettrack.manager.ui.screens.MaintenanceScreen
import com.fleettrack.manager.ui.screens.MapScreen
import com.fleettrack.manager.ui.screens.MoreScreen
import com.fleettrack.manager.ui.screens.ReportsScreen
import com.fleettrack.manager.ui.screens.ServerScreen
import com.fleettrack.manager.ui.screens.SettingsScreen
import com.fleettrack.manager.ui.screens.TasksScreen
import com.fleettrack.manager.ui.screens.UsersScreen
import com.fleettrack.manager.ui.screens.VehicleDetailScreen
import com.fleettrack.manager.ui.screens.VehiclesScreen

private data class Tab(val route: String, @androidx.annotation.StringRes val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("home", com.fleettrack.manager.R.string.tab_home, Icons.Default.Home),
    Tab("map", com.fleettrack.manager.R.string.tab_map, Icons.Default.Map),
    Tab("alerts", com.fleettrack.manager.R.string.tab_alerts, Icons.Default.NotificationsActive),
    Tab("reports", com.fleettrack.manager.R.string.tab_reports, Icons.Default.Assessment),
    Tab("more", com.fleettrack.manager.R.string.tab_more, Icons.Default.MoreHoriz),
)

@Composable
fun AppRoot(container: AppContainer) {
    val viewModel: AppViewModel = viewModel(factory = AppViewModelFactory(container))
    val session by viewModel.session.collectAsState()
    val error by viewModel.error.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)

    when (val state = session) {
        SessionState.Loading -> LoadingBox()
        SessionState.LoggedOut -> LoginScreen(
            serverUrl = settings?.serverUrl ?: "",
            email = settings?.email ?: "",
            loading = false,
            error = error,
            onLogin = viewModel::login,
            onClearError = viewModel::clearError,
        )
        is SessionState.LoggedIn -> MainScaffold(viewModel, state.user.administrator)
    }
}

@Composable
private fun MainScaffold(viewModel: AppViewModel, isAdmin: Boolean) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = tabs.any { it.route == route }
    val showOnMap: (Long) -> Unit = { id ->
        viewModel.focusOnMap(id)
        navController.navigate("map") {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
        }
    }

    Scaffold(
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo("home") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = androidx.compose.ui.res.stringResource(tab.label)) },
                            label = { Text(androidx.compose.ui.res.stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            NavHost(navController = navController, startDestination = "home") {
                composable("home") {
                    HomeScreen(
                        viewModel = viewModel,
                        onVehicleClick = { navController.navigate("vehicle/$it") },
                        onHistory = { navController.navigate("history/$it") },
                        onFuel = { navController.navigate("fuel/$it") },
                        onShowOnMap = { showOnMap(it) },
                        onDocuments = { navController.navigate("documents") },
                        onAlerts = {
                            navController.navigate("alerts") {
                                popUpTo("home") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
                composable("map") {
                    MapScreen(
                        viewModel = viewModel,
                        onVehicleClick = { navController.navigate("vehicle/$it") },
                        onHistory = { navController.navigate("history/$it") },
                    )
                }
                composable("vehicles") {
                    VehiclesScreen(
                        viewModel = viewModel,
                        onVehicleClick = { navController.navigate("vehicle/$it") },
                    )
                }
                composable("alerts") { AlertsScreen(viewModel, onVehicleClick = { navController.navigate("vehicle/$it") }) }
                composable("reports") { ReportsScreen(viewModel) }
                composable("more") {
                    MoreScreen(
                        isAdmin = isAdmin,
                        onNavigate = { navController.navigate(it) },
                    )
                }
                composable(
                    "vehicle/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) { entry ->
                    VehicleDetailScreen(
                        viewModel = viewModel,
                        deviceId = entry.arguments!!.getLong("id"),
                        onBack = { navController.popBackStack() },
                        onHistory = { navController.navigate("history/$it") },
                        onCommands = { navController.navigate("commands/$it") },
                        onFuel = { navController.navigate("fuel/$it") },
                        onShowOnMap = { showOnMap(it) },
                    )
                }
                composable(
                    "history/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) {
                    HistoryScreen(
                        viewModel = viewModel,
                        deviceId = it.arguments!!.getLong("id"),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    "commands/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) {
                    CommandsScreen(
                        viewModel = viewModel,
                        deviceId = it.arguments!!.getLong("id"),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("fuel") { FuelScreen(viewModel, initialDeviceId = null, onBack = { navController.popBackStack() }) }
                composable(
                    "fuel/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) {
                    FuelScreen(
                        viewModel = viewModel,
                        initialDeviceId = it.arguments!!.getLong("id"),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("documents") { DocumentsScreen(viewModel) }
                composable("tasks") { TasksScreen(viewModel) }
                composable("expenses") { ExpensesScreen(viewModel) }
                composable("chat") { ChatScreen(viewModel) }
                composable("geofences") { GeofencesScreen(viewModel) }
                composable("drivers") { DriversScreen(viewModel) }
                composable("maintenances") { MaintenanceScreen(viewModel) }
                composable("groups") { GroupsScreen(viewModel) }
                composable("users") { UsersScreen(viewModel) }
                composable("server") { ServerScreen(viewModel) }
                composable("settings") { SettingsScreen(viewModel, onAlertSettings = { navController.navigate("alert-settings") }) }
                composable("alert-settings") { AlertsScreen(viewModel, onVehicleClick = { navController.navigate("vehicle/$it") }, initialTab = 1) }
            }
        }
    }
}