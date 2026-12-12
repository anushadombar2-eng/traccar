package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.R
import androidx.compose.ui.res.stringResource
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
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.fleettrack.manager.core.model.Maintenance
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenanceScreen(viewModel: AppViewModel) {
    val items by viewModel.maintenances.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false) }

    FleetScreen(title = stringResource(R.string.more_maintenance), subtitle = stringResource(R.string.maintenance_count, items.size)) { padding ->
        Scaffold(
            floatingActionButton = {
                FloatingActionButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_maintenance))
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { inner ->
            if (items.isEmpty()) {
                EmptyState(stringResource(R.string.no_maintenance), stringResource(R.string.no_maintenance_body))
            } else {
                LazyColumn(
                    modifier = Modifier.padding(padding).padding(inner).fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { items(items, key = { it.id }) { item ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        stringResource(R.string.maintenance_every, maintenanceTypeName(item.type), item.period.toInt()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { viewModel.api.delete("api/maintenance/${item.id}") }
                                        viewModel.refresh()
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("totalDistance") }
        var period by remember { mutableStateOf("10000") }
        var typeMenu by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.add_maintenance)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, modifier = Modifier.fillMaxWidth())
                    ExposedDropdownMenuBox(expanded = typeMenu, onExpandedChange = { typeMenu = it }) {
                        OutlinedTextField(
                            value = maintenanceTypeName(type),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.type)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeMenu) },
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                            listOf("totalDistance", "hours", "date").forEach { option ->
                                DropdownMenuItem(text = { Text(maintenanceTypeName(option)) }, onClick = { type = option; typeMenu = false })
                            }
                        }
                    }
                    OutlinedTextField(period, { period = it }, label = { Text(stringResource(R.string.interval)) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching {
                                val created = viewModel.api.post<Maintenance>(
                                    "api/maintenance",
                                    mapOf(
                                        "name" to name,
                                        "type" to type,
                                        "start" to 0.0,
                                        "period" to (period.toDoubleOrNull() ?: 0.0),
                                        "attributes" to emptyMap<String, String>(),
                                    ),
                                )
                                devices.keys.forEach { id ->
                                    viewModel.api.post<JsonElement>(
                                        "api/permissions",
                                        mapOf("deviceId" to id, "maintenanceId" to created.id),
                                    )
                                }
                            }
                            showAdd = false
                            viewModel.refresh()
                        }
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
@Composable
private fun maintenanceTypeName(type: String): String = when (type) {
    "totalDistance" -> stringResource(R.string.maint_distance)
    "hours" -> stringResource(R.string.maint_hours)
    "date" -> stringResource(R.string.maint_date)
    else -> type
}
