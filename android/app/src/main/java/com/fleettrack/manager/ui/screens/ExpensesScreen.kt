package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.ui.components.expenseCategoryName
import androidx.compose.ui.platform.LocalContext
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
import com.fleettrack.manager.core.model.Expense
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch

private val categories = listOf("Fuel", "Maintenance", "Insurance", "Toll", "Other")

@Composable
fun ExpensesScreen(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsState()
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Expense>>(emptyList()) }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        items = runCatching { viewModel.api.get<List<Expense>>("api/expenses") }.getOrDefault(emptyList())
    }

    FleetScreen(title = stringResource(R.string.more_expenses), subtitle = stringResource(R.string.more_expenses_sub)) { padding ->
        Scaffold(
            floatingActionButton = {
                FloatingActionButton(onClick = { editing = null; showDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_expense))
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { inner ->
            if (items.isEmpty()) {
                EmptyState(stringResource(R.string.no_expenses), stringResource(R.string.no_expenses_body))
            } else {
                LazyColumn(
                    modifier = Modifier.padding(padding).padding(inner).fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.id }) { item ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${expenseCategoryName(LocalContext.current, item.category)} · ${devices[item.deviceId]?.name ?: stringResource(R.string.no_vehicle)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "₹${String.format("%.2f", item.amount)} · ${formatTime(item.expenseDate, "d MMM")}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                IconButton(onClick = { editing = item; showDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.edit))
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { viewModel.api.delete("api/expenses/${item.id}") }
                                        reload++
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

    if (showDialog) {
        ExpenseDialog(
            expense = editing,
            devices = devices.values.sortedBy { it.name },
            onDismiss = { showDialog = false },
            onSave = { name, deviceId, category, amount, date, notes ->
                scope.launch {
                    val body = mapOf(
                        "name" to name,
                        "deviceId" to deviceId,
                        "category" to category,
                        "amount" to amount,
                        "expenseDate" to date,
                        "notes" to notes,
                    )
                    runCatching {
                        if (editing == null) {
                            viewModel.api.post<Expense>("api/expenses", body)
                        } else {
                            viewModel.api.put<Expense>("api/expenses/${editing!!.id}", body)
                        }
                    }
                    showDialog = false
                    reload++
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseDialog(
    expense: Expense?,
    devices: List<com.fleettrack.manager.core.model.Device>,
    onDismiss: () -> Unit,
    onSave: (String, Long, String, Double, String?, String) -> Unit,
) {
    var name by remember { mutableStateOf(expense?.name ?: "") }
    var category by remember { mutableStateOf(expense?.category ?: "Fuel") }
    var amount by remember { mutableStateOf(expense?.amount?.toString() ?: "") }
    var deviceId by remember { mutableStateOf(expense?.deviceId ?: 0L) }
    var date by remember { mutableStateOf(expense?.expenseDate?.take(10) ?: "") }
    var notes by remember { mutableStateOf(expense?.notes ?: "") }
    var categoryMenu by remember { mutableStateOf(false) }
    var deviceMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (expense == null) stringResource(R.string.add_expense) else stringResource(R.string.edit_expense)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.expense)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text(stringResource(R.string.amount)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(expanded = categoryMenu, onExpandedChange = { categoryMenu = it }) {
                    OutlinedTextField(
                        value = expenseCategoryName(LocalContext.current, category),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.category)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        categories.forEach { option ->
                            DropdownMenuItem(text = { Text(expenseCategoryName(LocalContext.current, option)) }, onClick = { category = option; categoryMenu = false })
                        }
                    }
                }
                ExposedDropdownMenuBox(expanded = deviceMenu, onExpandedChange = { deviceMenu = it }) {
                    OutlinedTextField(
                        value = devices.firstOrNull { it.id == deviceId }?.name ?: stringResource(R.string.no_vehicle),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.vehicle)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(deviceMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = deviceMenu, onDismissRequest = { deviceMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.no_vehicle)) }, onClick = { deviceId = 0; deviceMenu = false })
                        devices.forEach { device ->
                            DropdownMenuItem(
                                text = { Text(device.name) },
                                onClick = { deviceId = device.id; deviceMenu = false },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text(stringResource(R.string.date_format)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.notes)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val iso = date.takeIf { it.isNotBlank() }?.let { "${it}T00:00:00Z" }
                    onSave(name, deviceId, category, amount.toDoubleOrNull() ?: 0.0, iso, notes)
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
