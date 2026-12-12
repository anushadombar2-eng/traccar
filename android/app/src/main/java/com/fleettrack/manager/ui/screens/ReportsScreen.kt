package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.ui.components.eventName
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.CalendarItem
import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.core.model.GeofenceItem
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.ReportSchedule
import com.fleettrack.manager.core.model.StopItem
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.TripItem
import com.fleettrack.manager.core.model.dayRange
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatDuration
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.theme.FleetAmber
import com.fleettrack.manager.ui.theme.FleetBlue
import com.fleettrack.manager.ui.theme.FleetGray
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant

private data class ReportType(
    val key: String,
    @StringRes val label: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
    val color: Color,
)

private val reportTypes = listOf(
    ReportType("daily", R.string.rep_daily, R.string.rep_daily_sub, Icons.Default.Today, FleetBlue),
    ReportType("summary", R.string.rep_summary, R.string.rep_summary_sub, Icons.Default.BarChart, FleetBlue),
    ReportType("trips", R.string.rep_trips, R.string.rep_trips_sub, Icons.Default.DirectionsCar, FleetGreen),
    ReportType("stops", R.string.rep_stops, R.string.rep_stops_sub, Icons.Default.LocalParking, FleetAmber),
    ReportType("overspeeds", R.string.rep_overspeed, R.string.rep_overspeed_sub, Icons.Default.Speed, FleetRed),
    ReportType("ignition", R.string.rep_ignition, R.string.rep_ignition_sub, Icons.Default.Key, FleetGreen),
    ReportType("fuel", R.string.rep_fuel, R.string.rep_fuel_sub, Icons.Default.LocalGasStation, FleetAmber),
    ReportType("geofences", R.string.rep_geofence, R.string.rep_geofence_sub, Icons.Default.Place, FleetBlue),
    ReportType("events", R.string.rep_alerts, R.string.rep_alerts_sub, Icons.Default.NotificationsActive, FleetRed),
    ReportType("route", R.string.rep_route, R.string.rep_route_sub, Icons.Default.Route, FleetGray),
)

private val periods = listOf(
    "today" to R.string.today,
    "yesterday" to R.string.yesterday,
    "week" to R.string.last_7_days,
    "month" to R.string.last_30_days,
)

/** Period in the phone's time zone. */
private fun periodRange(key: String): Pair<Instant, Instant> = when (key) {
    "yesterday" -> dayRange(1)
    "week" -> dayRange(6).first to Instant.now()
    "month" -> dayRange(29).first to Instant.now()
    else -> dayRange(0)
}

/** A generated report: rows of label → value, the first column is the card title. */
private data class ReportResult(val rows: List<LinkedHashMap<String, String>>, val total: String?)

@Composable
fun ReportsScreen(viewModel: AppViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val type = reportTypes.firstOrNull { it.key == open }
    androidx.activity.compose.BackHandler(enabled = type != null) { open = null }
    FleetScreen(
        title = if (type == null) stringResource(R.string.tab_reports) else stringResource(type.label),
        subtitle = if (type == null) stringResource(R.string.reports_subtitle) else stringResource(type.description),
        navigationIcon = if (type == null) null else {
            { IconButton(onClick = { open = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (type != null) {
                ReportView(viewModel, type)
            } else {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.reports_pick)) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.reports_scheduled)) })
                }
                if (tab == 0) ReportPicker { open = it } else ScheduledTab(viewModel)
            }
        }
    }
}

@Composable
private fun ReportPicker(onOpen: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(reportTypes.chunked(2)) { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { type ->
                    Card(
                        modifier = Modifier.weight(1f).fillMaxHeight().clickable { onOpen(type.key) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Box(Modifier.size(40.dp).background(type.color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(type.icon, contentDescription = null, tint = type.color)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(stringResource(type.label), fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(
                                stringResource(type.description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                minLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReportView(viewModel: AppViewModel, type: ReportType) {
    val devices by viewModel.devices.collectAsState()
    val geofences by viewModel.geofences.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val distanceUnit = settings?.distanceUnit ?: "km"
    val speedUnit = settings?.speedUnit ?: "kmh"
    val context = LocalContext.current

    var period by rememberSaveable { mutableStateOf("today") }
    // Empty selection means all vehicles.
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var picker by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ReportResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ids = selectedIds.ifEmpty { devices.keys }

    LaunchedEffect(type.key, period, selectedIds, devices.keys) {
        if (ids.isEmpty()) return@LaunchedEffect
        loading = true
        error = null
        val (from, to) = periodRange(period)
        val params = buildList<Pair<String, String?>> {
            add("from" to from.toString())
            add("to" to to.toString())
            ids.forEach { add("deviceId" to it.toString()) }
        }
        runCatching {
            buildReport(context, viewModel, type.key, params, devices, geofences.associate { it.id to it.name }, distanceUnit, speedUnit)
        }.onSuccess { result = it }.onFailure { error = it.message; result = null }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            periods.forEach { (key, label) ->
                FilterChip(selected = period == key, onClick = { period = key }, label = { Text(stringResource(label)) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { picker = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        selectedIds.isEmpty() -> stringResource(R.string.all_vehicles_count, devices.size)
                        selectedIds.size == 1 -> devices[selectedIds.first()]?.name ?: ""
                        else -> stringResource(R.string.vehicles_selected, selectedIds.size)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val rows = result?.rows.orEmpty()
            IconButton(enabled = rows.isNotEmpty(), onClick = { shareCsv(context, context.getString(type.label), rows) }) {
                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.export_csv))
            }
        }
        result?.total?.let { total ->
            Text(
                total,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            result?.rows.isNullOrEmpty() -> EmptyState(stringResource(R.string.report_empty), stringResource(R.string.report_empty_body), type.icon)
            else -> {
                val rows = result!!.rows
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows.take(300)) { row -> ReportRowCard(row, type.color) }
                    if (rows.size > 300) {
                        item {
                            Text(
                                stringResource(R.string.report_truncated, rows.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (picker) {
        DevicePickerDialog(
            devices = devices.values.sortedBy { it.name.lowercase() },
            selected = selectedIds,
            onDismiss = { picker = false },
            onConfirm = { selectedIds = it; picker = false },
        )
    }
}

@Composable
private fun ReportRowCard(row: LinkedHashMap<String, String>, color: Color) {
    val entries = row.entries.toList()
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.dp, Color.Transparent),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box(Modifier.width(4.dp).height(36.dp).background(color, CircleShape))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(entries.first().value, fontWeight = FontWeight.SemiBold)
                entries.drop(1).filter { it.value.isNotBlank() }.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        pair.forEach { (label, value) ->
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DevicePickerDialog(
    devices: List<Device>,
    selected: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit,
) {
    var current by remember { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_vehicle)) },
        text = {
            LazyColumn {
                item {
                    Row(Modifier.fillMaxWidth().clickable { current = emptySet() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = current.isEmpty(), onCheckedChange = { current = emptySet() })
                        Text(stringResource(R.string.doc_all_vehicles), fontWeight = FontWeight.SemiBold)
                    }
                }
                items(devices) { device ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            current = if (current.contains(device.id)) current - device.id else current + device.id
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = current.contains(device.id),
                            onCheckedChange = { current = if (it) current + device.id else current - device.id },
                        )
                        Text(device.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(current) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ScheduledTab(viewModel: AppViewModel) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<ReportSchedule>>(emptyList()) }
    var calendars by remember { mutableStateOf<List<CalendarItem>>(emptyList()) }
    var showAdd by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        items = runCatching { viewModel.api.get<List<ReportSchedule>>("api/reports") }.getOrDefault(emptyList())
        calendars = runCatching { viewModel.api.get<List<CalendarItem>>("api/calendars") }.getOrDefault(emptyList())
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            stringResource(R.string.scheduled_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth(), enabled = calendars.isNotEmpty()) {
            Text(stringResource(R.string.schedule_report))
        }
        if (calendars.isEmpty()) {
            Text(
                stringResource(R.string.schedule_needs_calendar),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            EmptyState(stringResource(R.string.no_scheduled), null)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.description.ifBlank { item.type }, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${item.type} · ${calendars.firstOrNull { it.id == item.calendarId }?.name ?: item.calendarId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching { viewModel.api.delete("api/reports/${item.id}") }.onFailure { error = it.message }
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

    if (showAdd) {
        ScheduleDialog(
            calendars = calendars,
            onDismiss = { showAdd = false },
            onSave = { type, description, calendarId ->
                showAdd = false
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
                            viewModel.api.post<Unit>(
                                "api/permissions/bulk",
                                deviceIds.map { mapOf("deviceId" to it, "reportId" to report.id) },
                            )
                        }
                    }.onFailure { error = it.message }
                    reload++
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
    val scheduleTypes = listOf(
        "summary" to R.string.rep_summary,
        "trips" to R.string.rep_trips,
        "stops" to R.string.rep_stops,
        "events" to R.string.rep_alerts,
    )
    var type by remember { mutableStateOf("summary") }
    val defaultName = stringResource(R.string.rep_summary)
    var description by remember { mutableStateOf(defaultName) }
    var calendar by remember { mutableStateOf(calendars.firstOrNull()?.id ?: 0L) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.schedule_report)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.report_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    scheduleTypes.forEach { (key, label) ->
                        FilterChip(selected = type == key, onClick = { type = key }, label = { Text(stringResource(label)) })
                    }
                }
                Text(stringResource(R.string.schedule_when), style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    calendars.forEach { item ->
                        FilterChip(selected = calendar == item.id, onClick = { calendar = item.id }, label = { Text(item.name) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = calendar != 0L && description.isNotBlank(), onClick = { onSave(type, description, calendar) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private suspend fun buildReport(
    context: Context,
    viewModel: AppViewModel,
    key: String,
    params: List<Pair<String, String?>>,
    devices: Map<Long, Device>,
    geofenceNames: Map<Long, String>,
    distanceUnit: String,
    speedUnit: String,
): ReportResult {
    fun s(id: Int) = context.getString(id)
    fun name(deviceId: Long, fallback: String = deviceId.toString()) = devices[deviceId]?.name ?: fallback
    return when (key) {
        "daily", "summary" -> {
            val query = if (key == "daily") params + ("daily" to "true") else params
            val items = viewModel.api.get<List<SummaryItem>>("api/reports/summary", query)
            val rows = items.map { item ->
                linkedMapOf(
                    s(R.string.col_vehicle) to if (key == "daily") "${name(item.deviceId, item.deviceName)} · ${formatTime(item.startTime, "d MMM")}" else name(item.deviceId, item.deviceName),
                    s(R.string.distance) to distanceText(item.distance, distanceUnit),
                    s(R.string.engine_on) to formatDuration(item.engineHours),
                    s(R.string.top_speed) to speedText(item.maxSpeed, speedUnit),
                    s(R.string.col_avg_speed) to speedText(item.averageSpeed, speedUnit),
                    s(R.string.fuel_used) to if (item.spentFuel > 0) String.format("%.1f L", item.spentFuel) else "",
                )
            }
            ReportResult(rows, context.getString(R.string.report_total_distance, distanceText(items.sumOf { it.distance }, distanceUnit)))
        }
        "trips" -> {
            val items = viewModel.api.get<List<TripItem>>("api/reports/trips", params)
            val rows = items.map { item ->
                linkedMapOf(
                    s(R.string.col_vehicle) to "${name(item.deviceId, item.deviceName)} · ${formatTime(item.startTime, "d MMM, HH:mm")}",
                    s(R.string.col_from) to (item.startAddress ?: ""),
                    s(R.string.col_to) to (item.endAddress ?: ""),
                    s(R.string.distance) to distanceText(item.distance, distanceUnit),
                    s(R.string.col_duration) to formatDuration(item.duration),
                    s(R.string.top_speed) to speedText(item.maxSpeed, speedUnit),
                    s(R.string.driver) to (item.driverName ?: ""),
                )
            }
            ReportResult(rows, context.getString(R.string.report_trips_total, items.size, distanceText(items.sumOf { it.distance }, distanceUnit)))
        }
        "stops" -> {
            val items = viewModel.api.get<List<StopItem>>("api/reports/stops", params)
            val rows = items.map { item ->
                linkedMapOf(
                    s(R.string.col_vehicle) to "${name(item.deviceId, item.deviceName)} · ${formatTime(item.startTime, "d MMM, HH:mm")}",
                    s(R.string.col_duration) to formatDuration(item.duration),
                    s(R.string.col_until) to formatTime(item.endTime, "d MMM, HH:mm"),
                    s(R.string.address) to (item.address ?: String.format("%.5f, %.5f", item.latitude, item.longitude)),
                )
            }
            ReportResult(rows, context.getString(R.string.report_count, items.size))
        }
        "overspeeds", "ignition", "fuel", "events" -> {
            val types = when (key) {
                "overspeeds" -> listOf("deviceOverspeed", "alertOverspeed")
                "ignition" -> listOf("ignitionOn", "ignitionOff")
                "fuel" -> listOf("deviceFuelDrop", "deviceFuelIncrease")
                else -> listOf("allEvents")
            }
            val items = viewModel.api.get<List<GpsEvent>>("api/reports/events", params + types.map { "type" to it })
                .sortedByDescending { it.eventTime }
            val rows = items.map { event ->
                val attributes = event.attributes
                val speed = Attr.double(attributes, "speed")?.let {
                    // alertOverspeed stores km/h, deviceOverspeed stores knots.
                    speedText(if (event.type == "alertOverspeed") it / 1.852 else it, speedUnit)
                }
                val fuel = if (event.type.startsWith("deviceFuel")) {
                    val before = Attr.double(attributes, "before")
                    val after = Attr.double(attributes, "after")
                    if (before != null && after != null) String.format("%.1f → %.1f", before, after) else ""
                } else ""
                linkedMapOf(
                    s(R.string.col_vehicle) to "${name(event.deviceId)} · ${formatTime(event.eventTime, "d MMM, HH:mm")}",
                    s(R.string.col_event) to eventName(context, event.type),
                    s(R.string.speed) to (speed ?: ""),
                    s(R.string.fuel) to fuel,
                    s(R.string.cat_geofence) to (geofenceNames[event.geofenceId] ?: ""),
                )
            }
            ReportResult(rows, context.getString(R.string.report_count, items.size))
        }
        "geofences" -> {
            val query = params + geofenceNames.keys.map { "geofenceId" to it.toString() }
            val items = viewModel.api.get<List<GeofenceItem>>("api/reports/geofences", query)
            val rows = items.map { item ->
                linkedMapOf(
                    s(R.string.col_vehicle) to "${name(item.deviceId, item.deviceName)} · ${geofenceNames[item.geofenceId] ?: item.geofenceId}",
                    s(R.string.col_entered) to formatTime(item.startTime, "d MMM, HH:mm"),
                    s(R.string.col_left) to formatTime(item.endTime, "d MMM, HH:mm"),
                )
            }
            ReportResult(rows, context.getString(R.string.report_count, items.size))
        }
        else -> {
            val items = viewModel.api.get<List<Position>>("api/reports/route", params)
            val rows = items.map { position ->
                linkedMapOf(
                    s(R.string.col_vehicle) to "${name(position.deviceId)} · ${formatTime(position.fixTime, "d MMM, HH:mm:ss")}",
                    s(R.string.speed) to speedText(position.speed, speedUnit),
                    s(R.string.address) to (position.address ?: ""),
                    s(R.string.col_coordinates) to String.format("%.6f, %.6f", position.latitude, position.longitude),
                )
            }
            ReportResult(rows, context.getString(R.string.report_count, items.size))
        }
    }
}

private fun shareCsv(context: Context, title: String, rows: List<LinkedHashMap<String, String>>) {
    if (rows.isEmpty()) return
    val headers = rows.first().keys.toList()
    val csv = buildString {
        // Byte order mark so Excel opens Hindi text correctly.
        append('\uFEFF')
        appendLine(headers.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
        rows.forEach { row ->
            appendLine(headers.joinToString(",") { "\"${(row[it] ?: "").replace("\"", "\"\"")}\"" })
        }
    }
    val directory = File(context.cacheDir, "reports").apply { mkdirs() }
    val safeName = title.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').lowercase().ifBlank { "report" }
    val file = File(directory, "$safeName.csv")
    file.writeText(csv)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.export_csv)))
}
