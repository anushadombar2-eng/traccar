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
import com.fleettrack.manager.core.model.Driver
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch

@Composable
fun DriversScreen(viewModel: AppViewModel) {
    val drivers by viewModel.drivers.collectAsState()
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false) }
    val list = drivers.values.sortedBy { it.name }

    FleetScreen(title = stringResource(R.string.more_drivers), subtitle = stringResource(R.string.drivers_count, list.size)) { padding ->
        Scaffold(
            floatingActionButton = {
                FloatingActionButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_driver))
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { inner ->
            if (list.isEmpty()) {
                EmptyState(stringResource(R.string.no_drivers), stringResource(R.string.no_drivers_body))
            } else {
                LazyColumn(
                    modifier = Modifier.padding(padding).padding(inner).fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { items(list, key = { it.id }) { driver ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(driver.name, fontWeight = FontWeight.SemiBold)
                                    val phoneText = com.fleettrack.manager.core.model.Attr.string(driver.attributes, "phone")
                                    Text(
                                        listOfNotNull(driver.uniqueId, phoneText).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { viewModel.api.delete("api/drivers/${driver.id}") }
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
        var uniqueId by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.add_driver)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(uniqueId, { uniqueId = it }, label = { Text(stringResource(R.string.driver_identifier)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        phone,
                        { phone = it.filter { c -> c.isDigit() || c == '+' } },
                        label = { Text(stringResource(R.string.phone_optional)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && uniqueId.isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching {
                                viewModel.api.post<Driver>(
                                    "api/drivers",
                                    mapOf(
                                        "name" to name,
                                        "uniqueId" to uniqueId,
                                        "attributes" to if (phone.isBlank()) emptyMap() else mapOf("phone" to phone),
                                    ),
                                )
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