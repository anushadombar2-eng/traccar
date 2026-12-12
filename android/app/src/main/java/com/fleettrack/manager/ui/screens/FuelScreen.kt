package com.fleettrack.manager.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.core.model.FuelChange
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.dayRange
import com.fleettrack.manager.core.model.detectFuelChanges
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.fuelReading
import com.fleettrack.manager.core.model.fuelText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.LineChart
import com.fleettrack.manager.ui.components.MiniStat
import com.fleettrack.manager.ui.components.SectionTitle
import com.fleettrack.manager.ui.components.StatusDot
import com.fleettrack.manager.ui.components.navigateTo
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import java.time.Instant
import androidx.compose.ui.res.stringResource
import com.fleettrack.manager.R

private val fuelPeriods = listOf("today" to R.string.today, "yesterday" to R.string.yesterday, "week" to R.string.last_7_days)

private fun fuelPeriodRange(key: String): Pair<Instant, Instant> = when (key) {
    "yesterday" -> dayRange(1)
    "week" -> dayRange(6).first to Instant.now()
    else -> dayRange(0)
}

private data class FuelData(
    val route: List<Position>,
    val changes: List<FuelChange>,
    val summary: SummaryItem?,
)

@Composable
fun FuelScreen(viewModel: AppViewModel, initialDeviceId: Long?, onBack: (() -> Unit)?) {
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val distanceUnit = settings?.distanceUnit ?: "km"
    val context = LocalContext.current
    val loadError = stringResource(R.string.fuel_load_error)

    var deviceId by rememberSaveable { mutableStateOf(initialDeviceId ?: -1L) }
    var period by rememberSaveable { mutableStateOf("today") }
    var picker by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<FuelData?>(null) }
    val device = devices[deviceId]

    LaunchedEffect(deviceId, period) {
        data = null
        error = null
        if (deviceId < 0) return@LaunchedEffect
        loading = true
        val (from, to) = fuelPeriodRange(period)
        val params = listOf<Pair<String, String?>>(
            "deviceId" to deviceId.toString(),
            "from" to from.toString(),
            "to" to to.toString(),
        )
        runCatching {
            val route = viewModel.api.get<List<Position>>("api/reports/route", params)
            val summary = runCatching {
                viewModel.api.get<List<SummaryItem>>("api/reports/summary", params).firstOrNull()
            }.getOrNull()
            // 5 liters or 5 percent within 30 minutes counts as a refill or a drop.
            FuelData(route, detectFuelChanges(route, threshold = 5.0), summary)
        }.onSuccess { data = it }.onFailure { error = it.message ?: loadError }
        loading = false
    }

    FleetScreen(
        title = stringResource(R.string.fuel),
        subtitle = device?.name ?: stringResource(R.string.fuel_subtitle),
        navigationIcon = if (onBack == null) null else {
            { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } }
        },
    ) { padding ->
        if (device == null) {
            FleetFuelOverview(viewModel, Modifier.padding(padding)) { deviceId = it }
            return@FleetScreen
        }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(device.name, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.change_vehicle))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fuelPeriods.forEach { (key, label) ->
                        FilterChip(selected = period == key, onClick = { period = key }, label = { Text(stringResource(label)) })
                    }
                }
            }
            item {
                val current = fuelReading(positions[deviceId])
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.LocalGasStation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.current_fuel), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(fuelText(current), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            formatTime(positions[deviceId]?.fixTime),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            when {
                loading -> item {
                    Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator()
                    }
                }
                error != null -> item { Text(error!!, color = MaterialTheme.colorScheme.error) }
                data != null -> fuelDetails(data!!, distanceUnit) { change ->
                    navigateTo(context, change.latitude, change.longitude, device.name)
                }
            }
        }
    }

    if (picker) {
        AlertDialog(
            onDismissRequest = { picker = false },
            title = { Text(stringResource(R.string.select_vehicle)) },
            text = {
                LazyColumn {
                    items(devices.values.sortedBy { it.name.lowercase() }, key = { it.id }) { item ->
                        Text(
                            item.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { deviceId = item.id; picker = false }
                                .padding(vertical = 12.dp),
                            fontWeight = if (item.id == deviceId) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picker = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.fuelDetails(
    data: FuelData,
    distanceUnit: String,
    onNavigate: (FuelChange) -> Unit,
) {
    val readings = data.route.mapNotNull { position -> fuelReading(position)?.let { position to it } }
    if (readings.isEmpty()) {
        item {
            EmptyState(
                stringResource(R.string.no_fuel_data),
                stringResource(R.string.no_fuel_data_body),
                Icons.Default.LocalGasStation,
            )
        }
        return
    }
    val unit = readings.first().second.unit
    val refills = data.changes.filter { it.isRefill }
    val drops = data.changes.filter { !it.isRefill }
    val distanceMeters = data.summary?.distance ?: 0.0
    val used = data.summary?.spentFuel?.takeIf { it > 0 }
    val mileage = if (used != null && unit == "L" && distanceMeters > 0) {
        String.format("%.1f km/L", distanceMeters / 1000.0 / used)
    } else {
        "—"
    }

    item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    MiniStat(stringResource(R.string.fuel_used), used?.let { String.format("%.1f %s", it, unit) } ?: "—", Modifier.weight(1f))
                    MiniStat(stringResource(R.string.distance), distanceText(distanceMeters, distanceUnit), Modifier.weight(1f))
                    MiniStat(stringResource(R.string.mileage), mileage, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    MiniStat(stringResource(R.string.refills), "${refills.size} · ${String.format("%.1f", refills.sumOf { it.amount })} $unit", Modifier.weight(1f))
                    MiniStat(stringResource(R.string.drops), "${drops.size} · ${String.format("%.1f", -drops.sumOf { it.amount })} $unit", Modifier.weight(1f))
                }
            }
        }
    }

    item {
        // Keep the chart responsive for long periods by sampling at most 300 points.
        val step = (readings.size / 300).coerceAtLeast(1)
        val sampled = readings.filterIndexed { index, _ -> index % step == 0 }
        val markers = data.changes.mapNotNull { change ->
            val index = sampled.indexOfFirst { it.first.fixTime == change.time }
                .takeIf { it >= 0 }
                ?: sampled.indexOfLast { (it.first.fixTime ?: "") <= (change.time ?: "") }.takeIf { it >= 0 }
            index?.let { it to if (change.isRefill) FleetGreen else FleetRed }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.fuel_level_unit, unit), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                LineChart(sampled.map { it.second.value.toFloat() }, markers = markers)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(sampled.first().first.fixTime), style = MaterialTheme.typography.labelSmall)
                    Text(formatTime(sampled.last().first.fixTime), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    item { SectionTitle(stringResource(R.string.refills_and_drops)) }
    if (data.changes.isEmpty()) {
        item {
            Text(
                stringResource(R.string.no_changes),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    items(data.changes.reversed()) { change ->
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onNavigate(change) },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (change.isRefill) FleetGreen else FleetRed, 10)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (change.isRefill) stringResource(R.string.refill) else stringResource(R.string.fuel_drop),
                        fontWeight = FontWeight.SemiBold,
                        color = if (change.isRefill) FleetGreen else FleetRed,
                    )
                    Text(
                        String.format("%.1f → %.1f %s", change.before, change.after, change.unit),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (change.address != null) {
                        Text(
                            change.address,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        String.format("%+.1f %s", change.amount, change.unit),
                        fontWeight = FontWeight.Bold,
                        color = if (change.isRefill) FleetGreen else FleetRed,
                    )
                    Text(formatTime(change.time), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun FleetFuelOverview(viewModel: AppViewModel, modifier: Modifier, onSelect: (Long) -> Unit) {
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val today by viewModel.todaySummary.collectAsState()
    val list = devices.values.sortedWith(
        compareBy({ fuelReading(positions[it.id]) == null }, { it.name.lowercase() }),
    )
    if (list.isEmpty()) {
        EmptyState(stringResource(R.string.no_vehicles), stringResource(R.string.no_vehicles_fuel), Icons.Default.LocalGasStation)
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item {
            Text(
                stringResource(R.string.fleet_fuel_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        items(list, key = { it.id }) { device ->
            val reading = fuelReading(positions[device.id])
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(device.id) }.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(device.name, fontWeight = FontWeight.SemiBold)
                    val used = today[device.id]?.spentFuel?.takeIf { it > 0 }
                    Text(
                        if (reading == null) stringResource(R.string.no_fuel_sensor) else stringResource(R.string.used_today, used?.let { String.format("%.1f %s", it, reading.unit) } ?: "—"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(fuelText(reading), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }
    }
}
