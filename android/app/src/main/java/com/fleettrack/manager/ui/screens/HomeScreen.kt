package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.ui.components.eventName
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.VehicleState
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.fuelReading
import com.fleettrack.manager.core.model.fuelText
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.core.model.vehicleState
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.screens.documentAlerts
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.MiniStat
import com.fleettrack.manager.ui.components.QuickAction
import com.fleettrack.manager.ui.components.SectionTitle
import com.fleettrack.manager.ui.components.StateBadge
import com.fleettrack.manager.ui.components.StateTile
import com.fleettrack.manager.ui.components.StatusDot
import com.fleettrack.manager.ui.components.dial
import com.fleettrack.manager.ui.components.driverName
import com.fleettrack.manager.ui.components.driverPhone
import com.fleettrack.manager.ui.components.navigateTo
import com.fleettrack.manager.ui.components.sinceText
import com.fleettrack.manager.ui.components.stateColor
import androidx.compose.ui.res.stringResource
import com.fleettrack.manager.R
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed

/**
 * Owner dashboard: fleet totals by state, today's distance and alerts,
 * and a card per vehicle with one-tap actions.
 */
@Composable
fun HomeScreen(
    viewModel: AppViewModel,
    onVehicleClick: (Long) -> Unit,
    onHistory: (Long) -> Unit,
    onFuel: (Long) -> Unit,
    onShowOnMap: (Long) -> Unit,
    onDocuments: () -> Unit,
    onAlerts: () -> Unit,
) {
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val drivers by viewModel.drivers.collectAsState()
    val connected by viewModel.connected.collectAsState()
    val user by viewModel.user.collectAsState()
    val today by viewModel.todaySummary.collectAsState()
    val todayAlerts by viewModel.todayAlerts.collectAsState()
    val rules by viewModel.notifications.collectAsState()
    val parking = com.fleettrack.manager.ui.parkingVehicles(rules)
    val refreshing by viewModel.refreshing.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val speedUnit = settings?.speedUnit ?: "kmh"
    val distanceUnit = settings?.distanceUnit ?: "km"
    val context = LocalContext.current

    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var keyword by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(devices.keys) { viewModel.loadToday() }

    val states = devices.values.associate { it.id to vehicleState(it, positions[it.id]) }
    fun count(state: VehicleState) = states.values.count { it == state }
    val list = devices.values
        .filter { device -> filter == null || states[device.id]?.name == filter }
        .filter { device ->
            keyword.isBlank() || device.name.contains(keyword, true) || device.uniqueId.contains(keyword, true)
        }
        .sortedWith(compareBy({ states[it.id]?.ordinal ?: 99 }, { it.name.lowercase() }))
    val totalDistance = today.values.sumOf { it.distance }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Header(
                name = user?.name?.ifBlank { null } ?: user?.email ?: "",
                connected = connected,
                refreshing = refreshing,
                onRefresh = viewModel::refresh,
                totalVehicles = devices.size,
                todayDistance = distanceText(totalDistance, distanceUnit),
                alertsToday = todayAlerts.size,
                onAlerts = onAlerts,
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StateTile(stringResource(R.string.all), devices.size, MaterialTheme.colorScheme.primary, filter == null, { filter = null }, Modifier.weight(1f))
                listOf(VehicleState.RUNNING, VehicleState.IDLE, VehicleState.STOPPED, VehicleState.OFFLINE).forEach { state ->
                    StateTile(
                        stringResource(state.labelRes),
                        count(state),
                        stateColor(state),
                        filter == state.name,
                        { filter = if (filter == state.name) null else state.name },
                        Modifier.weight(1f),
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.search_vehicle)) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        val expiring = documentAlerts(devices.values)
        if (expiring.isNotEmpty() && filter == null && keyword.isBlank()) {
            item {
                val (firstDevice, firstDocument, firstDate) = expiring.first()
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onDocuments),
                    colors = CardDefaults.cardColors(containerColor = FleetRed.copy(alpha = 0.08f)),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = FleetRed)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.doc_banner_title, expiring.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(
                                    R.string.doc_banner_body,
                                    stringResource(firstDocument.label),
                                    firstDevice.name,
                                    firstDate.format(java.time.format.DateTimeFormatter.ofPattern("d MMM")),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.see_all),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (todayAlerts.isNotEmpty() && filter == null && keyword.isBlank()) {
            item {
                RecentAlerts(todayAlerts.take(3), devices, onAlerts, Modifier.padding(horizontal = 16.dp))
            }
        }
        item {
            SectionTitle(
                text = if (filter == null) stringResource(R.string.my_vehicles) else stringResource(R.string.state_vehicles, stringResource(VehicleState.valueOf(filter!!).labelRes)),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Text(
                    "${list.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (list.isEmpty()) {
            item { EmptyState(stringResource(R.string.no_vehicles), stringResource(R.string.no_vehicles_body)) }
        }
        items(list, key = { it.id }) { device ->
            val position = positions[device.id]
            OwnerVehicleCard(
                device = device,
                position = position,
                state = states[device.id] ?: VehicleState.NO_DATA,
                today = today[device.id],
                speedUnit = speedUnit,
                distanceUnit = distanceUnit,
                driver = driverName(position, drivers),
                phone = driverPhone(device, position, drivers),
                onClick = { onVehicleClick(device.id) },
                onHistory = { onHistory(device.id) },
                onFuel = { onFuel(device.id) },
                onMap = { onShowOnMap(device.id) },
                onCall = { phone -> dial(context, phone) },
                onNavigate = {
                    if (position != null) navigateTo(context, position.latitude, position.longitude, device.name)
                },
                modifier = Modifier.padding(horizontal = 16.dp),
                parked = device.id in parking,
            )
        }
    }
}

@Composable
private fun Header(
    name: String,
    connected: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    totalVehicles: Int,
    todayDistance: String,
    alertsToday: Int,
    onAlerts: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(primary, primary.copy(alpha = 0.82f))),
                RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            )
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (name.isNotBlank()) stringResource(R.string.home_hello_name, name) else stringResource(R.string.home_hello), color = Color.White, style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (connected) Color(0xFF86EFAC) else Color(0xFFFCA5A5), 8)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (connected) stringResource(R.string.live_on) else stringResource(R.string.reconnecting),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            IconButton(onClick = onAlerts) {
                Icon(Icons.Default.NotificationsActive, contentDescription = stringResource(R.string.alerts), tint = Color.White)
            }
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh), tint = Color.White)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(end = 12.dp)) {
            HeaderStat(stringResource(R.string.vehicles), totalVehicles.toString(), Modifier.weight(1f))
            HeaderStat(stringResource(R.string.distance_today), todayDistance, Modifier.weight(1.3f))
            HeaderStat(stringResource(R.string.alerts_today), alertsToday.toString(), Modifier.weight(1f).clickable(onClick = onAlerts))
        }
    }
}

@Composable
private fun HeaderStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun RecentAlerts(
    events: List<GpsEvent>,
    devices: Map<Long, Device>,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.todays_alerts), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onSeeAll) { Text(stringResource(R.string.see_all)) }
            }
            events.forEachIndexed { index, event ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (event.type == "deviceFuelIncrease") FleetGreen else FleetRed, 8)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(eventName(event.type), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            devices[event.deviceId]?.name ?: stringResource(R.string.vehicle_n, event.deviceId.toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(formatTime(event.eventTime, "HH:mm"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun OwnerVehicleCard(
    device: Device,
    position: Position?,
    state: VehicleState,
    today: SummaryItem?,
    speedUnit: String,
    distanceUnit: String,
    driver: String?,
    phone: String?,
    onClick: () -> Unit,
    onHistory: () -> Unit,
    onFuel: () -> Unit,
    onMap: () -> Unit,
    onCall: (String) -> Unit,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier,
    parked: Boolean = false,
) {
    val accent = stateColor(state)
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Spacer(Modifier.width(5.dp).fillMaxHeight().background(accent))
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            device.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(driver, stringResource(R.string.updated_since, sinceText(device.lastUpdate ?: position?.fixTime))).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (parked) {
                        Icon(
                            Icons.Default.LocalParking,
                            contentDescription = stringResource(R.string.parking_mode),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    StateBadge(state)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    MiniStat(stringResource(R.string.speed), position?.let { speedText(it.speed, speedUnit) } ?: "—", Modifier.weight(1f))
                    MiniStat(stringResource(R.string.today), today?.let { distanceText(it.distance, distanceUnit) } ?: "—", Modifier.weight(1f))
                    val fuel = fuelReading(position)
                    if (fuel != null) {
                        MiniStat(stringResource(R.string.fuel), fuelText(fuel), Modifier.weight(1f))
                    } else {
                        MiniStat(stringResource(R.string.top_speed), today?.let { speedText(it.maxSpeed, speedUnit) } ?: "—", Modifier.weight(1f))
                    }
                }
                if (position?.address != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        position.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceAround) {
                    QuickAction(Icons.Default.Map, stringResource(R.string.tab_map), onMap)
                    QuickAction(Icons.Default.History, stringResource(R.string.history), onHistory)
                    QuickAction(Icons.Default.LocalGasStation, stringResource(R.string.fuel), onFuel)
                    QuickAction(Icons.Default.Directions, stringResource(R.string.navigate), onNavigate)
                    if (phone != null) {
                        QuickAction(Icons.Default.Call, stringResource(R.string.call_driver), { onCall(phone) }, color = FleetGreen)
                    }
                }
            }
        }
    }
}
