package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.ui.components.taskStatusName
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
import com.fleettrack.manager.core.model.Task
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
fun TasksScreen(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsState()
    val scope = rememberCoroutineScope()
    var tasks by remember { mutableStateOf<List<Task>>(emptyList()) }
    var editing by remember { mutableStateOf<Task?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        tasks = runCatching { viewModel.api.get<List<Task>>("api/tasks") }.getOrDefault(emptyList())
    }

    FleetScreen(title = stringResource(R.string.more_tasks), subtitle = stringResource(R.string.more_tasks_sub)) { padding ->
        Scaffold(
            floatingActionButton = {
                FloatingActionButton(onClick = { editing = null; showDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_task))
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { inner ->
            if (tasks.isEmpty()) {
                EmptyState(stringResource(R.string.no_tasks), stringResource(R.string.no_tasks_body))
            } else {
                LazyColumn(
                    modifier = Modifier.padding(padding).padding(inner).fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(task.title, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${devices[task.deviceId]?.name ?: stringResource(R.string.no_vehicle)} · ${taskStatusName(LocalContext.current, task.status)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (task.dueDate != null) {
                                        Text(
                                            stringResource(R.string.due_date, formatTime(task.dueDate, "d MMM")),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                                IconButton(onClick = { editing = task; showDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.edit))
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { viewModel.api.delete("api/tasks/${task.id}") }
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
        TaskDialog(
            task = editing,
            devices = devices.values.sortedBy { it.name },
            onDismiss = { showDialog = false },
            onSave = { title, deviceId, status, dueDate, description ->
                scope.launch {
                    val body = mapOf(
                        "title" to title,
                        "deviceId" to deviceId,
                        "status" to status,
                        "dueDate" to dueDate,
                        "description" to description,
                    )
                    runCatching {
                        if (editing == null) {
                            viewModel.api.post<Task>("api/tasks", body)
                        } else {
                            viewModel.api.put<Task>("api/tasks/${editing!!.id}", body)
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
private fun TaskDialog(
    task: Task?,
    devices: List<com.fleettrack.manager.core.model.Device>,
    onDismiss: () -> Unit,
    onSave: (String, Long, String, String?, String) -> Unit,
) {
    var title by remember { mutableStateOf(task?.title ?: "") }
    var description by remember { mutableStateOf(task?.description ?: "") }
    var status by remember { mutableStateOf(task?.status ?: "Pending") }
    var deviceId by remember { mutableStateOf(task?.deviceId ?: 0L) }
    var dueDate by remember { mutableStateOf(task?.dueDate?.take(10) ?: "") }
    var deviceMenu by remember { mutableStateOf(false) }
    var statusMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (task == null) stringResource(R.string.add_task) else stringResource(R.string.edit_task)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.task)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it },
                    label = { Text(stringResource(R.string.due_date_format)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(expanded = statusMenu, onExpandedChange = { statusMenu = it }) {
                    OutlinedTextField(
                        value = taskStatusName(LocalContext.current, status),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.status)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(statusMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                        listOf("Pending", "In progress", "Completed").forEach { option ->
                            DropdownMenuItem(text = { Text(taskStatusName(LocalContext.current, option)) }, onClick = { status = option; statusMenu = false })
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
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    val iso = dueDate.takeIf { it.isNotBlank() }?.let { "${it}T00:00:00Z" }
                    onSave(title, deviceId, status, iso, description)
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
