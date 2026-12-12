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
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.ui.components.FleetScreen

private data class MoreItem(val route: String, val title: String, val subtitle: String, val icon: ImageVector, val adminOnly: Boolean = false)

private val items = listOf(
    MoreItem("vehicles", "All vehicles", "Search and filter every vehicle", Icons.Default.DirectionsCar),
    MoreItem("fuel", "Fuel", "Fuel level, refills and drops", Icons.Default.LocalGasStation),
    MoreItem("tasks", "Tasks", "Fleet work and reminders", Icons.Default.TaskAlt),
    MoreItem("expenses", "Expenses", "Fuel, maintenance and costs", Icons.Default.ReceiptLong),
    MoreItem("chat", "Chat", "Messages with devices", Icons.Default.Chat),
    MoreItem("geofences", "Geofences", "Zones and boundaries", Icons.Default.Layers),
    MoreItem("drivers", "Drivers", "Driver assignments", Icons.Default.Person),
    MoreItem("maintenances", "Maintenance", "Service schedules", Icons.Default.Build),
    MoreItem("groups", "Groups", "Organize your fleet", Icons.Default.Group),
    MoreItem("users", "Users", "Accounts and access", Icons.Default.People, adminOnly = true),
    MoreItem("server", "Server", "Server configuration", Icons.Default.Settings, adminOnly = true),
    MoreItem("settings", "Settings", "App preferences", Icons.Default.Settings),
)

@Composable
fun MoreScreen(isAdmin: Boolean, onNavigate: (String) -> Unit) {
    FleetScreen(title = "More", subtitle = "Fleet tools and settings") { padding ->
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
                            Text(it.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                it.subtitle,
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