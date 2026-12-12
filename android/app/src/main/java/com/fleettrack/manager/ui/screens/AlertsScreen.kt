package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.ui.components.eventName
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Sos
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.NotificationRule
import com.fleettrack.manager.core.model.dayRange
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.parseInstant
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.isParkingRule
import com.fleettrack.manager.ui.parkingVehicles
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.theme.FleetAmber
import com.fleettrack.manager.ui.theme.FleetBlue
import com.fleettrack.manager.ui.theme.FleetGray
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Attribute that marks the alert rules managed by the simple switches. */
private const val QUICK_KEY = "fleetQuick"

private data class RuleSpec(val type: String, val attributes: Map<String, Any> = emptyMap())

private data class ValueSpec(val attribute: String, @StringRes val unit: Int, val default: Int, val min: Int, val max: Int)

private data class QuickAlert(
    val key: String,
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val icon: ImageVector,
    val color: Color,
    val rules: List<RuleSpec>,
    val value: ValueSpec? = null,
)

private val alarmPower = "powerCut,powerOff,lowBattery,lowPower,tampering,removing,gpsAntennaCut,jamming"
private val alarmSos = "sos,accident"

private val quickAlerts = listOf(
    QuickAlert(
        "overspeed", R.string.qa_overspeed, R.string.qa_overspeed_sub, Icons.Default.Speed, FleetRed,
        listOf(RuleSpec("alertOverspeed", mapOf("duration" to 0, "ignoreRepeatMinutes" to 10))),
        ValueSpec("speedLimit", R.string.unit_kmh, 60, 10, 200),
    ),
    QuickAlert(
        "ignition", R.string.qa_ignition, R.string.qa_ignition_sub, Icons.Default.Key, FleetGreen,
        listOf(RuleSpec("ignitionOn"), RuleSpec("ignitionOff")),
    ),
    QuickAlert(
        "trip", R.string.qa_trip, R.string.qa_trip_sub, Icons.Default.DirectionsCar, FleetBlue,
        listOf(RuleSpec("deviceMoving"), RuleSpec("deviceStopped")),
    ),
    QuickAlert(
        "longStop", R.string.qa_long_stop, R.string.qa_long_stop_sub, Icons.Default.LocalParking, FleetAmber,
        listOf(RuleSpec("alertStopDuration")),
        ValueSpec("duration", R.string.unit_minutes, 30, 5, 1440),
    ),
    QuickAlert(
        "longIdle", R.string.qa_long_idle, R.string.qa_long_idle_sub, Icons.Default.HourglassBottom, FleetAmber,
        listOf(RuleSpec("alertIdleDuration")),
        ValueSpec("duration", R.string.unit_minutes, 15, 5, 240),
    ),
    QuickAlert(
        "geofence", R.string.qa_geofence, R.string.qa_geofence_sub, Icons.Default.Place, FleetBlue,
        listOf(RuleSpec("geofenceEnter"), RuleSpec("geofenceExit")),
    ),
    QuickAlert(
        "power", R.string.qa_power, R.string.qa_power_sub, Icons.Default.BatteryAlert, FleetRed,
        listOf(RuleSpec("alarm", mapOf("alarms" to alarmPower))),
    ),
    QuickAlert(
        "sos", R.string.qa_sos, R.string.qa_sos_sub, Icons.Default.Sos, FleetRed,
        listOf(RuleSpec("alarm", mapOf("alarms" to alarmSos))),
    ),
    QuickAlert(
        "fuel", R.string.qa_fuel, R.string.qa_fuel_sub, Icons.Default.LocalGasStation, FleetAmber,
        listOf(RuleSpec("deviceFuelDrop"), RuleSpec("deviceFuelIncrease")),
    ),
    QuickAlert(
        "offline", R.string.qa_offline, R.string.qa_offline_sub, Icons.Default.CloudOff, FleetGray,
        listOf(RuleSpec("alertOfflineDuration")),
        ValueSpec("duration", R.string.unit_minutes, 60, 10, 2880),
    ),
)

private enum class EventCategory(@StringRes val label: Int, val icon: ImageVector, val color: Color, val types: Set<String>) {
    OVERSPEED(R.string.cat_overspeed, Icons.Default.Speed, FleetRed, setOf("deviceOverspeed", "alertOverspeed")),
    IGNITION(R.string.cat_ignition, Icons.Default.Key, FleetGreen, setOf("ignitionOn", "ignitionOff")),
    TRIP(R.string.cat_trip, Icons.Default.DirectionsCar, FleetBlue, setOf("deviceMoving", "deviceStopped", "alertStartMoving", "alertMoveDuration")),
    STOP(R.string.cat_stop, Icons.Default.LocalParking, FleetAmber, setOf("alertStopDuration", "alertIdleDuration", "alertIgnitionDuration")),
    GEOFENCE(R.string.cat_geofence, Icons.Default.Place, FleetBlue, setOf("geofenceEnter", "geofenceExit")),
    ALARM(R.string.cat_alarm, Icons.Default.BatteryAlert, FleetRed, setOf("alarm")),
    FUEL(R.string.cat_fuel, Icons.Default.LocalGasStation, FleetAmber, setOf("deviceFuelDrop", "deviceFuelIncrease")),
    OFFLINE(R.string.cat_offline, Icons.Default.CloudOff, FleetGray, setOf("deviceOffline", "alertOfflineDuration")),
}

private fun categoryOf(type: String) = EventCategory.entries.firstOrNull { type in it.types }

private val feedTypes = EventCategory.entries.flatMap { it.types }

@Composable
fun AlertsScreen(viewModel: AppViewModel, onVehicleClick: (Long) -> Unit, initialTab: Int = 0) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    FleetScreen(title = stringResource(R.string.alerts), subtitle = stringResource(R.string.alerts_subtitle)) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.alerts_feed)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.alert_settings)) })
            }
            if (tab == 0) AlertFeed(viewModel, onVehicleClick) else AlertSettings(viewModel)
        }
    }
}

@Composable
private fun AlertFeed(viewModel: AppViewModel, onVehicleClick: (Long) -> Unit) {
    val devices by viewModel.devices.collectAsState()
    val geofences by viewModel.geofences.collectAsState()
    val liveEvents by viewModel.events.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val speedUnit = settings?.speedUnit ?: "kmh"
    var period by rememberSaveable { mutableStateOf(0L) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf<List<GpsEvent>>(emptyList()) }
    val deviceKey = devices.keys.sorted().joinToString(",")

    LaunchedEffect(period, deviceKey) {
        if (devices.isEmpty()) return@LaunchedEffect
        loading = true
        val (from, to) = if (period == 7L) dayRange(6).first to Instant.now() else dayRange(period)
        val params = buildList<Pair<String, String?>> {
            add("from" to from.toString())
            add("to" to to.toString())
            devices.keys.forEach { add("deviceId" to it.toString()) }
            feedTypes.forEach { add("type" to it) }
        }
        history = runCatching { viewModel.api.get<List<GpsEvent>>("api/reports/events", params) }.getOrDefault(emptyList())
        loading = false
    }

    // Events received live since the report was loaded show up at the top for "Today".
    val merged = (if (period == 0L) liveEvents.filter { it.type in feedTypes } else emptyList()) + history
    val rows = merged
        .distinctBy { if (it.id != 0L) it.id.toString() else "${it.deviceId}-${it.type}-${it.eventTime}" }
        .filter { category == null || categoryOf(it.type)?.name == category }
        .sortedByDescending { parseInstant(it.eventTime) ?: Instant.EPOCH }
    val zone = ZoneId.systemDefault()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(0L to R.string.today, 1L to R.string.yesterday, 7L to R.string.last_7_days).forEach { (key, label) ->
                FilterChip(selected = period == key, onClick = { period = key }, label = { Text(stringResource(label)) })
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = category == null, onClick = { category = null }, label = { Text(stringResource(R.string.all)) })
            EventCategory.entries.forEach { item ->
                val count = merged.count { it.type in item.types }
                FilterChip(
                    selected = category == item.name,
                    onClick = { category = if (category == item.name) null else item.name },
                    leadingIcon = { Icon(item.icon, contentDescription = null, tint = item.color, modifier = Modifier.size(18.dp)) },
                    label = { Text("${stringResource(item.label)} $count") },
                )
            }
        }
        when {
            loading && rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            rows.isEmpty() -> EmptyState(stringResource(R.string.no_alerts), stringResource(R.string.no_alerts_body), Icons.Default.NotificationsActive)
            else -> LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                var lastDay: LocalDate? = null
                rows.forEach { event ->
                    val day = parseInstant(event.eventTime)?.atZone(zone)?.toLocalDate()
                    if (day != null && day != lastDay) {
                        lastDay = day
                        item(key = "day-$day") {
                            Text(
                                formatTime(event.eventTime, "EEEE, d MMM"),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    item(key = "${event.id}-${event.deviceId}-${event.type}-${event.eventTime}") {
                        EventRow(
                            event = event,
                            vehicle = devices[event.deviceId]?.name ?: stringResource(R.string.vehicle_n, event.deviceId.toInt()),
                            detail = eventDetail(event, speedUnit, geofences.associate { it.id to it.name }),
                            onClick = { onVehicleClick(event.deviceId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun eventDetail(event: GpsEvent, speedUnit: String, geofenceNames: Map<Long, String>): String? {
    val attributes = event.attributes
    return when (event.type) {
        "alertOverspeed" -> Attr.double(attributes, "speed")?.let { speed ->
            val limit = Attr.double(attributes, "speedLimit")
            // The rule engine stores km/h; convert back to knots for the user's unit.
            val text = speedText(speed / 1.852, speedUnit)
            if (limit != null) stringResource(R.string.speed_with_limit, text, speedText(limit / 1.852, speedUnit)) else text
        }
        "deviceOverspeed" -> Attr.double(attributes, "speed")?.let { speed ->
            val limit = Attr.double(attributes, "speedLimit")
            val text = speedText(speed, speedUnit)
            if (limit != null) stringResource(R.string.speed_with_limit, text, speedText(limit, speedUnit)) else text
        }
        "geofenceEnter", "geofenceExit" -> geofenceNames[event.geofenceId]
        "alarm" -> Attr.string(attributes, "alarm")?.let { alarmName(it) }
        "alertStopDuration", "alertIdleDuration", "alertIgnitionDuration", "alertOfflineDuration" ->
            Attr.double(attributes, "duration")?.let { stringResource(R.string.minutes_value, it.toInt()) }
        else -> null
    }
}

@Composable
private fun alarmName(key: String): String = when (key) {
    "powerCut" -> stringResource(R.string.alarm_power_cut)
    "powerOff" -> stringResource(R.string.alarm_power_off)
    "lowBattery", "lowPower" -> stringResource(R.string.alarm_low_battery)
    "tampering", "removing" -> stringResource(R.string.alarm_tampering)
    "gpsAntennaCut" -> stringResource(R.string.alarm_gps_cut)
    "jamming" -> stringResource(R.string.alarm_jamming)
    "sos" -> stringResource(R.string.alarm_sos)
    "accident" -> stringResource(R.string.alarm_accident)
    "vibration" -> stringResource(R.string.alarm_vibration)
    else -> key.replace(Regex("([A-Z])"), " $1").replaceFirstChar { it.uppercase() }
}

@Composable
private fun EventRow(event: GpsEvent, vehicle: String, detail: String?, onClick: () -> Unit) {
    val category = categoryOf(event.type)
    val color = when (event.type) {
        "deviceFuelIncrease", "ignitionOn", "deviceMoving" -> FleetGreen
        else -> category?.color ?: FleetGray
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(color.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(category?.icon ?: Icons.Default.NotificationsActive, contentDescription = null, tint = color)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(eventName(event.type), fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(vehicle, detail).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(formatTime(event.eventTime, "HH:mm"), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun AlertSettings(viewModel: AppViewModel) {
    val rules by viewModel.notifications.collectAsState()
    val scope = rememberCoroutineScope()
    var busyKey by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<QuickAlert?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val quickRules = rules.groupBy { Attr.string(it.attributes, QUICK_KEY) }
    val otherRules = rules.filter { Attr.string(it.attributes, QUICK_KEY) == null && !isParkingRule(it) }
    val parkingCount = parkingVehicles(rules).size

    fun currentValue(alert: QuickAlert): Int? {
        val spec = alert.value ?: return null
        val rule = quickRules[alert.key]?.firstOrNull()
        return rule?.let { Attr.double(it.attributes, spec.attribute)?.toInt() } ?: spec.default
    }

    fun apply(alert: QuickAlert, enabled: Boolean, value: Int?) {
        busyKey = alert.key
        error = null
        scope.launch {
            runCatching {
                val existing = quickRules[alert.key].orEmpty()
                if (existing.isEmpty()) {
                    if (enabled) {
                        alert.rules.forEach { spec ->
                            val attributes = buildMap<String, Any> {
                                putAll(spec.attributes)
                                put(QUICK_KEY, alert.key)
                                if (alert.value != null) put(alert.value.attribute, value ?: alert.value.default)
                            }
                            viewModel.api.post<NotificationRule>(
                                "api/notifications",
                                mapOf(
                                    "type" to spec.type,
                                    "always" to true,
                                    "notificators" to "web",
                                    "description" to formatEventType(spec.type),
                                    "attributes" to attributes,
                                ),
                            )
                        }
                    }
                } else {
                    existing.forEach { rule ->
                        // Read and write the full object so fields this app doesn't model are kept.
                        val current = viewModel.api.get<JsonObject>("api/notifications/${rule.id}")
                        val attributes = current["attributes"]?.jsonObject.orEmpty().toMutableMap()
                        attributes["disabled"] = JsonPrimitive(!enabled)
                        if (alert.value != null && value != null) attributes[alert.value.attribute] = JsonPrimitive(value)
                        viewModel.api.put<JsonObject>(
                            "api/notifications/${rule.id}",
                            JsonObject(current + ("attributes" to JsonObject(attributes))),
                        )
                    }
                }
            }.onFailure { error = it.message }
            viewModel.reloadNotifications()
            busyKey = null
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                stringResource(R.string.alert_settings_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (error != null) {
            item { Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).background(FleetBlue.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Default.LocalParking, contentDescription = null, tint = FleetBlue) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.parking_mode), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.parking_summary, parkingCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        items(quickAlerts, key = { it.key }) { alert ->
            val existing = quickRules[alert.key].orEmpty()
            val enabled = existing.isNotEmpty() && existing.all { Attr.bool(it.attributes, "disabled") != true }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).background(alert.color.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(alert.icon, contentDescription = null, tint = alert.color) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(alert.title), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(alert.subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (alert.value != null) {
                            AssistChip(
                                onClick = { editing = alert },
                                label = { Text("${currentValue(alert)} ${stringResource(alert.value.unit)}") },
                                trailingIcon = { Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit), modifier = Modifier.size(16.dp)) },
                            )
                        }
                    }
                    if (busyKey == alert.key) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        Switch(checked = enabled, onCheckedChange = { apply(alert, it, currentValue(alert)) })
                    }
                }
            }
        }
        if (otherRules.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.other_rules),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(otherRules, key = { "rule-${it.id}" }) { rule ->
                val disabled = Attr.bool(rule.attributes, "disabled") == true
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.description.ifBlank { eventName(rule.type) }, fontWeight = FontWeight.SemiBold)
                            Text(
                                eventName(rule.type),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = !disabled,
                            onCheckedChange = { on ->
                                scope.launch {
                                    runCatching {
                                        val current = viewModel.api.get<JsonObject>("api/notifications/${rule.id}")
                                        val attributes = current["attributes"]?.jsonObject.orEmpty().toMutableMap()
                                        attributes["disabled"] = JsonPrimitive(!on)
                                        viewModel.api.put<JsonObject>(
                                            "api/notifications/${rule.id}",
                                            JsonObject(current + ("attributes" to JsonObject(attributes))),
                                        )
                                    }.onFailure { error = it.message }
                                    viewModel.reloadNotifications()
                                }
                            },
                        )
                        IconButton(onClick = {
                            scope.launch {
                                runCatching { viewModel.api.delete("api/notifications/${rule.id}") }.onFailure { error = it.message }
                                viewModel.reloadNotifications()
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(top = 8.dp), color = Color.Transparent) }
    }

    editing?.let { alert ->
        val spec = alert.value ?: return@let
        var text by remember(alert.key) { mutableStateOf(currentValue(alert)?.toString() ?: "") }
        val number = text.toIntOrNull()
        val valid = number != null && number in spec.min..spec.max
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(alert.title)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(spec.unit)) },
                    supportingText = { Text(stringResource(R.string.value_range, spec.min, spec.max)) },
                    isError = !valid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    val existing = quickRules[alert.key].orEmpty()
                    val enabled = existing.isEmpty() || existing.all { Attr.bool(it.attributes, "disabled") != true }
                    apply(alert, enabled, number)
                    editing = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
