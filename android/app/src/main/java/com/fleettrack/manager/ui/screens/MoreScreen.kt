package com.fleettrack.manager.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import com.fleettrack.manager.R
import com.fleettrack.manager.ui.components.FleetScreen

private data class MoreItem(val route: String, @StringRes val title: Int, @StringRes val subtitle: Int, val icon: ImageVector, val adminOnly: Boolean = false)

private val items = listOf(
    MoreItem("vehicles", R.string.more_vehicles, R.string.more_vehicles_sub, Icons.Default.DirectionsCar),
    MoreItem("fuel", R.string.fuel, R.string.more_fuel_sub, Icons.Default.LocalGasStation),
    MoreItem("documents", R.string.documents, R.string.documents_subtitle, Icons.Default.Description),
    MoreItem("tasks", R.string.more_tasks, R.string.more_tasks_sub, Icons.Default.TaskAlt),
    MoreItem("expenses", R.string.more_expenses, R.string.more_expenses_sub, Icons.Default.ReceiptLong),
    MoreItem("chat", R.string.more_chat, R.string.more_chat_sub, Icons.Default.Chat),
    MoreItem("geofences", R.string.more_geofences, R.string.more_geofences_sub, Icons.Default.Layers),
    MoreItem("drivers", R.string.more_drivers, R.string.more_drivers_sub, Icons.Default.Person),
    MoreItem("maintenances", R.string.more_maintenance, R.string.more_maintenance_sub, Icons.Default.Build),
    MoreItem("groups", R.string.more_groups, R.string.more_groups_sub, Icons.Default.Group),
    MoreItem("users", R.string.more_users, R.string.more_users_sub, Icons.Default.People, adminOnly = true),
    MoreItem("server", R.string.more_server, R.string.more_server_sub, Icons.Default.Settings, adminOnly = true),
    MoreItem("settings", R.string.more_settings, R.string.more_settings_sub, Icons.Default.Settings),
)

@Composable
fun MoreScreen(isAdmin: Boolean, onNavigate: (String) -> Unit) {
    FleetScreen(title = stringResource(R.string.more_title), subtitle = stringResource(R.string.more_subtitle)) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            items(items.filter { !it.adminOnly || isAdmin }) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clickable { onNavigate(it.route) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(it.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.padding(horizontal = 10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(it.title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(it.subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.height(16.dp),
                        )
                    }
                }
            }
        }
    }
}