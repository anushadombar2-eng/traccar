package com.fleettrack.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.NotificationRule
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.temporal.ChronoUnit

private val ruleTypes = listOf(
    "deviceOverspeed" to "Overspeed",
    "deviceOnline" to "Online",
    "deviceOffline" to "Offline",
    "deviceMoving" to "Moving",
    "deviceStopped" to "Stopped",
    "geofenceEnter" to "Geofence enter",
    "geofenceExit" to "Geofence exit",
    "ignitionOn" to "Ignition on",
    "ignitionOff" to "Ignition off",
    "alarm" to "Alarm",
)

@Composable
fun AlertsScreen(viewModel: AppViewModel) {
    var tab by remember { mutableStateOf(0) }
    FleetScreen(title = "Alerts", subtitle = "Rules and events") { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Rules") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Events") })
            }
            if (tab == 0) RulesTab(viewModel) else EventsTab(viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RulesTab(viewModel: AppViewModel) {
    val rules by viewModel.notifications.collectAsState()
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${rules.size} alert rules", style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { showAdd = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Add rule")
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(rules, key = { it.id }) { rule ->
                val disabled = Attr.bool(rule.attributes, "disabled") == true
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.description.ifBlank { formatEventType(rule.type) }, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${rule.notificators.ifBlank { "web" }} · ${if (rule.always) "All objects" else "Selected"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = !disabled,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    val updated = rule.copy(
                                        attributes = rule.attributes + ("disabled" to JsonPrimitive(!enabled)),
                                    )
                                    runCatching { viewModel.api.put<NotificationRule>("api/notifications/${rule.id}", updated) }
                                    viewModel.refresh()
                                }
                            },
                        )
                        IconButton(onClick = {
                            scope.launch {
                                runCatching { viewModel.api.delete("api/notifications/${rule.id}") }
                                viewModel.refresh()
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddRuleDialog(
            onDismiss = { showAdd = false },
            onAdd = { type ->
                scope.launch {
                    runCatching {
                        viewModel.api.post<NotificationRule>(
                            "api/notifications",
                            mapOf(
                                "type" to type,
                                "always" to true,
                                "notificators" to "web",
                                "attributes" to emptyMap<String, String>(),
                            ),
                        )
                    }
                    showAdd = false
                    viewModel.refresh()
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRuleDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(ruleTypes.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add alert rule") },
        text = {
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(
                    value = selected.second,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Event type") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    ruleTypes.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.second) },
                            onClick = { selected = option; expanded = false },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(selected.first) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EventsTab(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsState()
    val liveEvents by viewModel.events.collectAsState()
    var period by remember { mutableStateOf("live") }
    var history by remember { mutableStateOf<List<GpsEvent>>(emptyList()) }

    LaunchedEffect(period, devices) {
        if (period == "live") return@LaunchedEffect
        val hours = if (period == "day") 24L else 24L * 7
        val params = mutableListOf<Pair<String, String?>>(
            "from" to Instant.now().minus(hours, ChronoUnit.HOURS).toString(),
            "to" to Instant.now().toString(),
            "type" to "allEvents",
        )
        devices.keys.forEach { params.add("deviceId" to it.toString()) }
        history = runCatching { viewModel.api.get<List<GpsEvent>>("api/reports/events", params) }
            .getOrDefault(emptyList())
            .reversed()
    }

    val rows = if (period == "live") liveEvents else history
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("live" to "Live", "day" to "24 hours", "week" to "7 days").forEach { (key, label) ->
                androidx.compose.material3.FilterChip(
                    selected = period == key,
                    onClick = { period = key },
                    label = { Text(label) },
                )
            }
        }
        if (rows.isEmpty()) {
            EmptyState("No events", "No events in this period.")
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows, key = { "${it.id}-${it.eventTime}" }) { event ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(formatEventType(event.type), fontWeight = FontWeight.SemiBold)
                            Text(
                                "${devices[event.deviceId]?.name ?: event.deviceId} · ${formatTime(event.eventTime)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
