package com.fleettrack.manager.ui.screens

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fleettrack.manager.core.model.CalendarItem
import com.fleettrack.manager.core.model.GeofenceItem
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.ReportSchedule
import com.fleettrack.manager.core.model.StopItem
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.TripItem
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatDuration
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

private data class ReportType(val key: String, val label: String)

private val reportTypes = listOf(
    ReportType("summary", "General information"),
    ReportType("trips", "Travel sheet"),
    ReportType("stops", "Stops"),
    ReportType("overspeeds", "Overspeeds"),
    ReportType("ignition", "Ignition on/off"),
    ReportType("events", "Events"),
    ReportType("geofences", "Geofence in/out"),
    ReportType("route", "Route positions"),
)

private val periods = listOf(
    "today" to "Today",
    "yesterday" to "Yesterday",
    "week" to "Last 7 days",
    "month" to "Last 30 days",
)

private fun periodRange(key: String): Pair<Instant, Instant> {
    val now = Instant.now()
    return when (key) {
        "yesterday" -> now.minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.DAYS) to
            now.truncatedTo(ChronoUnit.DAYS)
        "week" -> now.minus(7, ChronoUnit.DAYS) to now
        "month" -> now.minus(30, ChronoUnit.DAYS) to now
        else -> now.truncatedTo(ChronoUnit.DAYS) to now
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(viewModel: AppViewModel) {
    var tab by remember { mutableStateOf(0) }
    FleetScreen(title = "Reports", subtitle = "Generate, export and schedule") { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Generate") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Scheduled") })
            }
            if (tab == 0) GenerateTab(viewModel) else ScheduledTab(viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenerateTab(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsState()
    val geofences by viewModel.geofences.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var type by remember { mutableStateOf(reportTypes.first()) }
    var typeMenu by remember { mutableStateOf(false) }
    var period by remember { mutableStateOf("today") }
    var periodMenu by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<LinkedHashMap<String, String>>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun generate() {
        val (from, to) = periodRange(period)
        val params = mutableListOf<Pair<String, String?>>(
            "from" to from.toString(),
            "to" to to.toString(),
        )
        selectedIds.forEach { params.add("deviceId" to it.toString()) }
        loading = true
        error = null
        scope.launch {
            runCatching {
                rows = when (type.key) {
                    "summary" -> summaryRows(viewModel, params, settings?.distanceUnit ?: "km", settings?.speedUnit ?: "kmh", devices)
                    "trips" -> tripRows(viewModel, params, settings?.distanceUnit ?: "km", settings?.speedUnit ?: "kmh", devices)
                    "stops" -> stopRows(viewModel, params, devices)
                    "overspeeds" -> eventRows(viewModel, params, devices, listOf("deviceOverspeed"), settings?.speedUnit ?: "kmh")
                    "ignition" -> eventRows(viewModel, params, devices, listOf("ignitionOn", "ignitionOff"), settings?.speedUnit ?: "kmh")
                    "events" -> eventRows(viewModel, params, devices, emptyList(), settings?.speedUnit ?: "kmh")
                    "geofences" -> geofenceRows(viewModel, params, devices, geofences.map { it.id })
                    else -> routeRows(viewModel, params, devices, settings?.speedUnit ?: "kmh")
                }
            }.onFailure { error = it.message }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ExposedDropdownMenuBox(expanded = typeMenu, onExpandedChange = { typeMenu = it }, modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = type.label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Report") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeMenu) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                    reportTypes.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = { type = option; typeMenu = false; rows = emptyList() },
                        )
                    }
                }
            }
            ExposedDropdownMenuBox(expanded = periodMenu, onExpandedChange = { periodMenu = it }, modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = periods.first { it.first == period }.second,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Period") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(periodMenu) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                    periods.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.second) },
                            onClick = { period = option.first; periodMenu = false },
                        )
                    }
                }
            }
        }
        Button(onClick = { showDevicePicker = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (selectedIds.isEmpty()) "Select vehicles" else "${selectedIds.size} vehicles selected")
        }
        Button(
            onClick = { generate() },
            enabled = selectedIds.isNotEmpty() && !loading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (loading) CircularProgressIndicator(modifier = Modifier.padding(2.dp), strokeWidth = 2.dp) else Text("Generate report")
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)

        if (rows.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${rows.size} rows", style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { shareCsv(context, type.label, rows) }) {
                    Icon(Icons.Default.Share, contentDescription = "Export CSV")
                }
            }
            val headers = rows.first().keys.toList()
            LazyColumn(Modifier.horizontalScroll(rememberScrollState())) {
                item {
                    Row(Modifier.padding(vertical = 6.dp)) {
                        headers.forEach { header ->
                            Text(
                                header,
                                modifier = Modifier.padding(horizontal = 10.dp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                items(rows.take(500)) { row ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        headers.forEach { header ->
                            Text(
                                row[header].orEmpty(),
                                modifier = Modifier.padding(horizontal = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
            if (rows.size > 500) {
                Text("Showing first 500 rows. Export for all ${rows.size}.", style = MaterialTheme.typography.bodySmall)
            }
        } else if (!loading) {
            EmptyState("No report yet", "Choose a report and vehicles, then tap Generate.")
        }
    }

    if (showDevicePicker) {
        DevicePickerDialog(
            devices = devices.values.sortedBy { it.name },
            selected = selectedIds,
            onDismiss = { showDevicePicker = false },
            onConfirm = { selectedIds = it; showDevicePicker = false },
        )
    }
}

@Composable
private fun DevicePickerDialog(
    devices: List<com.fleettrack.manager.core.model.Device>,
    selected: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
) {
    var current by remember { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select vehicles") },
        text = {
            LazyColumn {
                items(devices) { device ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = current.contains(device.id),
                            onCheckedChange = {
                                current = if (it) current + device.id else current - device.id
                            },
                        )
                        Text(device.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(current) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ScheduledTab(viewModel: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<ReportSchedule>>(emptyList()) }
    var calendars by remember { mutableStateOf<List<CalendarItem>>(emptyList()) }
    var showAdd by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        items = runCatching { viewModel.api.get<List<ReportSchedule>>("api/reports") }.getOrDefault(emptyList())
        calendars = runCatching { viewModel.api.get<List<CalendarItem>>("api/calendars") }.getOrDefault(emptyList())
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Schedule a report")
        }
        Spacer16()
        if (items.isEmpty()) {
            EmptyState("No scheduled reports", "Scheduled reports are emailed by the server.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.description.ifBlank { item.type }, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${item.type} · ${calendars.firstOrNull { it.id == item.calendarId }?.name ?: "Calendar ${item.calendarId}"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching { viewModel.api.delete("api/reports/${item.id}") }
                                    reload++
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        ScheduleDialog(
            calendars = calendars,
            onDismiss = { showAdd = false },
            onSave = { type, description, calendarId ->
                scope.launch {
                    runCatching {
                        val report = viewModel.api.post<ReportSchedule>(
                            "api/reports",
                            mapOf(
                                "type" to type,
                                "description" to description,
                                "calendarId" to calendarId,
                                "attributes" to emptyMap<String, String>(),
                            ),
                        )
                        val deviceIds = viewModel.devices.value.keys
                        if (deviceIds.isNotEmpty()) {
                            viewModel.api.post<JsonElement>(
                                "api/permissions/bulk",
                                deviceIds.map { mapOf("deviceId" to it, "reportId" to report.id) },
                            )
                        }
                        reload++
                    }
                    showAdd = false
                }
            },
        )
    }
}

@Composable
private fun ScheduleDialog(
    calendars: List<CalendarItem>,
    onDismiss: () -> Unit,
    onSave: (String, String, Long) -> Unit,
) {
    var type by remember { mutableStateOf("summary") }
    var description by remember { mutableStateOf("Daily summary") }
    var calendar by remember { mutableStateOf(calendars.firstOrNull()?.id ?: 0L) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule report") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = type,
                    onValueChange = { type = it },
                    label = { Text("Type (summary, trips, stops, events, route)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Calendar: ${calendars.firstOrNull { it.id == calendar }?.name ?: "None"}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    calendars.forEach { item ->
                        androidx.compose.material3.FilterChip(
                            selected = calendar == item.id,
                            onClick = { calendar = item.id },
                            label = { Text(item.name) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = calendar != 0L, onClick = { onSave(type, description, calendar) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Spacer16() {
    androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
}

private suspend fun summaryRows(
    viewModel: AppViewModel,
    params: List<Pair<String, String?>>,
    distanceUnit: String,
    speedUnit: String,
    devices: Map<Long, com.fleettrack.manager.core.model.Device>,
): List<LinkedHashMap<String, String>> =
    viewModel.api.get<List<SummaryItem>>("api/reports/summary", params).map { item ->
        linkedMapOf(
            "Object" to (devices[item.deviceId]?.name ?: item.deviceName),
            "Distance" to distanceText(item.distance, distanceUnit),
            "Top speed" to speedText(item.maxSpeed, speedUnit),
            "Average speed" to speedText(item.averageSpeed, speedUnit),
            "Engine hours" to formatDuration(item.engineHours),
        )
    }

private suspend fun tripRows(
    viewModel: AppViewModel,
    params: List<Pair<String, String?>>,
    distanceUnit: String,
    speedUnit: String,
    devices: Map<Long, com.fleettrack.manager.core.model.Device>,
): List<LinkedHashMap<String, String>> =
    viewModel.api.get<List<TripItem>>("api/reports/trips", params).map { item ->
        linkedMapOf(
            "Object" to (devices[item.deviceId]?.name ?: item.deviceName),
            "Start" to formatTime(item.startTime),
            "From" to (item.startAddress ?: ""),
            "End" to formatTime(item.endTime),
            "To" to (item.endAddress ?: ""),
            "Duration" to formatDuration(item.duration),
            "Distance" to distanceText(item.distance, distanceUnit),
            "Top speed" to speedText(item.maxSpeed, speedUnit),
            "Driver" to (item.driverName ?: ""),
        )
    }

private suspend fun stopRows(
    viewModel: AppViewModel,
    params: List<Pair<String, String?>>,
    devices: Map<Long, com.fleettrack.manager.core.model.Device>,
): List<LinkedHashMap<String, String>> =
    viewModel.api.get<List<StopItem>>("api/reports/stops", params).map { item ->
        linkedMapOf(
            "Object" to (devices[item.deviceId]?.name ?: item.deviceName),
            "Start" to formatTime(item.startTime),
            "End" to formatTime(item.endTime),
            "Duration" to formatDuration(item.duration),
            "Address" to (item.address ?: "${item.latitude}, ${item.longitude}"),
        )
    }

private suspend fun eventRows(
    viewModel: AppViewModel,
    params: List<Pair<String, String?>>,
    devices: Map<Long, com.fleettrack.manager.core.model.Device>,
    types: List<String>,
    speedUnit: String,
): List<LinkedHashMap<String, String>> {
    val query = params.toMutableList()
    if (types.isEmpty()) query.add("type" to "allEvents") else types.forEach { query.add("type" to it) }
    return viewModel.api.get<List<GpsEvent>>("api/reports/events", query).map { event ->
        linkedMapOf(
            "Object" to (devices[event.deviceId]?.name ?: event.deviceId.toString()),
            "Time" to formatTime(event.eventTime),
            "Event" to formatEventType(event.type),
            "Speed" to (event.attributes["speed"]?.toString()?.trim('"')?.toDoubleOrNull()?.let { speedText(it, speedUnit) } ?: ""),
        )
    }
}

private suspend fun geofenceRows(
    viewModel: AppViewModel,
    params: List<Pair<String, String?>>,
    devices: Map<Long, com.fleettrack.manager.core.model.Device>,
    geofenceIds: List<Long>,
): List<LinkedHashMap<String, String>> {
    val query = params.toMutableList()
    geofenceIds.forEach { query.add("geofenceId" to it.toString()) }
    return viewModel.api.get<List<GeofenceItem>>("api/reports/geofences", query).map { item ->
        linkedMapOf(
            "Object" to (devices[item.deviceId]?.name ?: item.deviceName),
            "Geofence" to item.geofenceId.toString(),
            "Entered" to formatTime(item.startTime),
            "Left" to formatTime(item.endTime),
        )
    }
}

private suspend fun routeRows(
    viewModel: AppViewModel,
    params: List<Pair<String, String?>>,
    devices: Map<Long, com.fleettrack.manager.core.model.Device>,
    speedUnit: String,
): List<LinkedHashMap<String, String>> =
    viewModel.api.get<List<Position>>("api/reports/route", params).map { position ->
        linkedMapOf(
            "Object" to (devices[position.deviceId]?.name ?: position.deviceId.toString()),
            "Time" to formatTime(position.fixTime),
            "Latitude" to "%.6f".format(position.latitude),
            "Longitude" to "%.6f".format(position.longitude),
            "Speed" to speedText(position.speed, speedUnit),
            "Address" to (position.address ?: ""),
        )
    }

private fun shareCsv(context: android.content.Context, title: String, rows: List<LinkedHashMap<String, String>>) {
    val headers = rows.first().keys.toList()
    val csv = buildString {
        appendLine(headers.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
        rows.forEach { row ->
            appendLine(headers.joinToString(",") { "\"${(row[it] ?: "").replace("\"", "\"\"")}\"" })
        }
    }
    val directory = File(context.cacheDir, "reports").apply { mkdirs() }
    val file = File(directory, "${title.replace(Regex("[^A-Za-z0-9]+") , "-").lowercase()}.csv")
    file.writeText(csv)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share report"))
}