package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.ui.components.eventName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.viewinterop.AndroidView
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.StopItem
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.TripItem
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatDuration
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.parseInstant
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.MiniStat
import com.fleettrack.manager.ui.theme.FleetAmber
import com.fleettrack.manager.ui.theme.FleetBlue
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import kotlinx.coroutines.delay
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private const val ROUTE_SOURCE = "history-route"
private const val MARKER_SOURCE = "history-markers"
private const val VEHICLE_SOURCE = "history-vehicle"
private const val VEHICLE_ARROW = "history-arrow"

// Speed bands for colouring the route, in km/h.
private const val SLOW_KMH = 40.0
private const val FAST_KMH = 70.0

private sealed interface TimelineItem {
    val start: Instant?

    data class Trip(val trip: TripItem) : TimelineItem {
        override val start get() = parseInstant(trip.startTime)
    }

    data class Stop(val number: Int, val stop: StopItem) : TimelineItem {
        override val start get() = parseInstant(stop.startTime)
    }
}

private data class HistoryData(
    val route: List<Position>,
    val trips: List<TripItem>,
    val stops: List<StopItem>,
    val events: List<GpsEvent>,
    val summary: SummaryItem?,
)

private val historyEventTypes = listOf(
    "deviceOverspeed", "alertOverspeed", "ignitionOn", "ignitionOff", "geofenceEnter", "geofenceExit",
    "alarm", "deviceFuelDrop", "deviceFuelIncrease", "alertStopDuration", "alertIdleDuration",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(viewModel: AppViewModel, deviceId: Long, onBack: () -> Unit) {
    val devices by viewModel.devices.collectAsState()
    val device = devices[deviceId]
    val settings by viewModel.settings.collectAsState(initial = null)
    val speedUnit = settings?.speedUnit ?: "kmh"
    val distanceUnit = settings?.distanceUnit ?: "km"
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()

    // Selected day as epoch day; -1 means "last 7 days".
    var day by rememberSaveable { mutableStateOf(LocalDate.now(zone).toEpochDay()) }
    var datePicker by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<HistoryData?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var playSpeed by remember { mutableFloatStateOf(1f) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var styleReady by remember { mutableStateOf(false) }

    val mapView = remember { HistoryMapView(context).apply { onCreate(null) } }

    DisposableEffect(Unit) {
        mapView.onStart(); mapView.onResume()
        onDispose { mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }

    val today = LocalDate.now(zone).toEpochDay()
    val range: Pair<Instant, Instant> = if (day < 0) {
        LocalDate.now(zone).minusDays(6).atStartOfDay(zone).toInstant() to Instant.now()
    } else {
        val date = LocalDate.ofEpochDay(day)
        val end = if (day == today) Instant.now() else date.plusDays(1).atStartOfDay(zone).toInstant()
        date.atStartOfDay(zone).toInstant() to end
    }

    LaunchedEffect(deviceId, day) {
        loading = true
        error = null
        playing = false
        index = 0
        val params = listOf<Pair<String, String?>>(
            "deviceId" to deviceId.toString(),
            "from" to range.first.toString(),
            "to" to range.second.toString(),
        )
        runCatching {
            HistoryData(
                route = viewModel.api.get<List<Position>>("api/reports/route", params),
                trips = runCatching { viewModel.api.get<List<TripItem>>("api/reports/trips", params) }.getOrDefault(emptyList()),
                stops = runCatching { viewModel.api.get<List<StopItem>>("api/reports/stops", params) }.getOrDefault(emptyList()),
                events = runCatching {
                    viewModel.api.get<List<GpsEvent>>("api/reports/events", params + historyEventTypes.map { "type" to it })
                }.getOrDefault(emptyList()),
                summary = runCatching { viewModel.api.get<List<SummaryItem>>("api/reports/summary", params).firstOrNull() }.getOrNull(),
            )
        }.onSuccess { data = it }.onFailure { error = it.message; data = null }
        loading = false
    }

    val route = data?.route.orEmpty()

    LaunchedEffect(playing, index, playSpeed, route) {
        if (playing && route.isNotEmpty()) {
            if (index >= route.lastIndex) {
                playing = false
            } else {
                delay((400 / playSpeed).toLong())
                index += 1
            }
        }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { map ->
            map.uiSettings.isLogoEnabled = false
            map.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) { style ->
                setupHistoryLayers(style)
                styleReady = true
            }
        }
    }

    // Draw the route and markers, and fit the camera once per loaded period.
    LaunchedEffect(styleReady, data) {
        if (!styleReady) return@LaunchedEffect
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                drawRoute(style, data)
                fitRoute(map, route)
            }
        }
    }

    // Move the playback marker; follow it while playing.
    LaunchedEffect(styleReady, route, index, playing) {
        if (!styleReady || route.isEmpty()) return@LaunchedEffect
        val current = route[index.coerceIn(0, route.lastIndex)]
        mapView.getMapAsync { map ->
            map.getStyle { style -> drawVehicle(style, current) }
            if (playing) map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(current.latitude, current.longitude)), 350)
        }
    }

    val timeline = remember(data) {
        val trips = data?.trips.orEmpty().map { TimelineItem.Trip(it) }
        val stops = data?.stops.orEmpty().mapIndexed { i, stop -> TimelineItem.Stop(i + 1, stop) }
        (trips + stops).sortedBy { it.start ?: Instant.EPOCH }
    }

    fun seekTo(time: String?) {
        val target = parseInstant(time) ?: return
        val found = route.indexOfFirst { (parseInstant(it.fixTime) ?: Instant.EPOCH) >= target }
        if (found >= 0) {
            playing = false
            index = found
            val point = route[found]
            mapView.getMapAsync { map ->
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.latitude, point.longitude), 15.0), 500)
            }
        }
    }

    FleetScreen(
        title = stringResource(R.string.history),
        subtitle = device?.name,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(selected = day == today, onClick = { day = today }, label = { Text(stringResource(R.string.today)) })
                FilterChip(selected = day == today - 1, onClick = { day = today - 1 }, label = { Text(stringResource(R.string.yesterday)) })
                FilterChip(selected = day < 0, onClick = { day = -1 }, label = { Text(stringResource(R.string.last_7_days)) })
                val customDay = day >= 0 && day < today - 1
                FilterChip(
                    selected = customDay,
                    onClick = { datePicker = true },
                    leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(if (customDay) formatTime(range.first.toString(), "d MMM") else stringResource(R.string.pick_date)) },
                )
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
                if (loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), MaterialTheme.shapes.small)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendDot(FleetGreen, stringResource(R.string.legend_slow))
                    LegendDot(FleetAmber, stringResource(R.string.legend_medium))
                    LegendDot(FleetRed, stringResource(R.string.legend_fast))
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp)),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    val summary = data?.summary
                    val drivingMillis = data?.trips.orEmpty().sumOf { it.duration }
                    Row(Modifier.fillMaxWidth()) {
                        MiniStat(stringResource(R.string.distance), summary?.let { distanceText(it.distance, distanceUnit) } ?: "—", Modifier.weight(1f))
                        MiniStat(stringResource(R.string.driving), if (data != null) formatDuration(drivingMillis) else "—", Modifier.weight(1f))
                        MiniStat(stringResource(R.string.stops), data?.stops?.size?.toString() ?: "—", Modifier.weight(1f))
                        MiniStat(stringResource(R.string.top_speed), summary?.let { speedText(it.maxSpeed, speedUnit) } ?: "—", Modifier.weight(1f))
                    }
                    when {
                        error != null -> Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        route.isEmpty() && !loading -> Text(
                            stringResource(R.string.no_route),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        route.isNotEmpty() -> {
                            val current = route[index.coerceIn(0, route.lastIndex)]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilledIconButton(onClick = {
                                    if (!playing && index >= route.lastIndex) index = 0
                                    playing = !playing
                                }) {
                                    Icon(
                                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                                    )
                                }
                                Slider(
                                    value = index.toFloat(),
                                    onValueChange = { playing = false; index = it.toInt() },
                                    valueRange = 0f..maxOf(1, route.lastIndex).toFloat(),
                                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                                )
                                listOf(1f, 4f, 10f).forEach { value ->
                                    Text(
                                        "${value.toInt()}x",
                                        modifier = Modifier.clickable { playSpeed = value }.padding(horizontal = 5.dp, vertical = 8.dp),
                                        color = if (playSpeed == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (playSpeed == value) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                            Text(
                                listOfNotNull(
                                    formatTime(current.fixTime, "d MMM, HH:mm"),
                                    speedText(current.speed, speedUnit),
                                    current.address,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.timeline)) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("${stringResource(R.string.alerts)} (${data?.events?.size ?: 0})") })
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(230.dp),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (tab == 0) {
                        if (timeline.isEmpty() && !loading) {
                            item { Text(stringResource(R.string.no_trips), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        items(timeline) { item ->
                            when (item) {
                                is TimelineItem.Trip -> TimelineRow(
                                    icon = Icons.Default.DirectionsCar,
                                    color = FleetBlue,
                                    title = stringResource(
                                        R.string.trip_line,
                                        distanceText(item.trip.distance, distanceUnit),
                                        formatDuration(item.trip.duration),
                                    ),
                                    subtitle = "${formatTime(item.trip.startTime, "HH:mm")} – ${formatTime(item.trip.endTime, "HH:mm")} · " +
                                        stringResource(R.string.top_speed_value, speedText(item.trip.maxSpeed, speedUnit)),
                                    detail = listOfNotNull(item.trip.startAddress, item.trip.endAddress).joinToString(" → ").ifBlank { null },
                                    onClick = { seekTo(item.trip.startTime) },
                                )
                                is TimelineItem.Stop -> TimelineRow(
                                    icon = Icons.Default.LocalParking,
                                    color = FleetAmber,
                                    title = stringResource(R.string.stop_line, item.number, formatDuration(item.stop.duration)),
                                    subtitle = "${formatTime(item.stop.startTime, "HH:mm")} – ${formatTime(item.stop.endTime, "HH:mm")}",
                                    detail = item.stop.address,
                                    onClick = { seekTo(item.stop.startTime) },
                                )
                            }
                        }
                    } else {
                        val events = data?.events.orEmpty()
                        if (events.isEmpty() && !loading) {
                            item { Text(stringResource(R.string.no_alerts), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        items(events, key = { "${it.id}-${it.eventTime}" }) { event ->
                            TimelineRow(
                                icon = Icons.Default.NotificationsActive,
                                color = if (event.type in setOf("deviceFuelIncrease", "ignitionOn")) FleetGreen else FleetRed,
                                title = eventName(event.type),
                                subtitle = formatTime(event.eventTime, "d MMM, HH:mm"),
                                detail = null,
                                onClick = { seekTo(event.eventTime) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (datePicker) {
        val todayMillis = LocalDate.now(zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = if (day >= 0) LocalDate.ofEpochDay(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else todayMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { datePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = it / 86_400_000L }
                    datePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { datePicker = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelSmall)
    Spacer(Modifier.width(8.dp))
}

@Composable
private fun TimelineRow(
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String,
    detail: String?,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!detail.isNullOrBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private class HistoryMapView(context: Context) : MapView(context)

private fun arrowBitmap(): Bitmap {
    val size = 64
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor("#1D4ED8") }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    val path = Path().apply {
        moveTo(size / 2f, 6f)
        lineTo(size - 10f, size - 8f)
        lineTo(size / 2f, size - 20f)
        lineTo(10f, size - 8f)
        close()
    }
    canvas.drawPath(path, fill)
    canvas.drawPath(path, stroke)
    return bitmap
}

private fun setupHistoryLayers(style: Style) {
    style.addImage(VEHICLE_ARROW, arrowBitmap())
    style.addSource(GeoJsonSource(ROUTE_SOURCE))
    style.addSource(GeoJsonSource(MARKER_SOURCE))
    style.addSource(GeoJsonSource(VEHICLE_SOURCE))
    style.addLayer(
        LineLayer("history-casing", ROUTE_SOURCE).withProperties(
            PropertyFactory.lineColor("#ffffff"),
            PropertyFactory.lineWidth(7f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    style.addLayer(
        LineLayer("history-line", ROUTE_SOURCE).withProperties(
            PropertyFactory.lineColor(Expression.get("color")),
            PropertyFactory.lineWidth(4.5f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    style.addLayer(
        CircleLayer("history-marker-circles", MARKER_SOURCE).withProperties(
            PropertyFactory.circleColor(Expression.get("color")),
            PropertyFactory.circleRadius(11f),
            PropertyFactory.circleStrokeColor("#ffffff"),
            PropertyFactory.circleStrokeWidth(2f),
        ),
    )
    style.addLayer(
        SymbolLayer("history-marker-labels", MARKER_SOURCE).withProperties(
            PropertyFactory.textField(Expression.get("label")),
            PropertyFactory.textSize(11f),
            PropertyFactory.textColor("#ffffff"),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
        ),
    )
    style.addLayer(
        SymbolLayer("history-vehicle-layer", VEHICLE_SOURCE).withProperties(
            PropertyFactory.iconImage(VEHICLE_ARROW),
            PropertyFactory.iconSize(0.55f),
            PropertyFactory.iconRotate(Expression.get("course")),
            PropertyFactory.iconRotationAlignment("map"),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
}

private fun speedColor(knots: Double): String {
    val kmh = knots * 1.852
    return when {
        kmh >= FAST_KMH -> "#DC2626"
        kmh >= SLOW_KMH -> "#D97706"
        else -> "#16A34A"
    }
}

private fun drawRoute(style: Style, data: HistoryData?) {
    val route = data?.route.orEmpty()
    val routeSource = style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE) ?: return
    val markerSource = style.getSourceAs<GeoJsonSource>(MARKER_SOURCE) ?: return
    if (route.size < 2) {
        routeSource.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    } else {
        // Join consecutive points of the same speed band into one line to keep the map fast.
        val features = mutableListOf<Feature>()
        var color = speedColor(route[1].speed)
        var points = mutableListOf(Point.fromLngLat(route[0].longitude, route[0].latitude))
        for (i in 1 until route.size) {
            val point = Point.fromLngLat(route[i].longitude, route[i].latitude)
            val next = speedColor(route[i].speed)
            if (next != color) {
                points.add(point)
                features += Feature.fromGeometry(LineString.fromLngLats(points)).apply { addStringProperty("color", color) }
                points = mutableListOf(point)
                color = next
            } else {
                points.add(point)
            }
        }
        if (points.size > 1) {
            features += Feature.fromGeometry(LineString.fromLngLats(points)).apply { addStringProperty("color", color) }
        }
        routeSource.setGeoJson(FeatureCollection.fromFeatures(features))
    }
    val markers = mutableListOf<Feature>()
    data?.stops.orEmpty().forEachIndexed { i, stop ->
        markers += Feature.fromGeometry(Point.fromLngLat(stop.longitude, stop.latitude)).apply {
            addStringProperty("color", "#D97706")
            addStringProperty("label", "P${i + 1}")
        }
    }
    if (route.isNotEmpty()) {
        markers += Feature.fromGeometry(Point.fromLngLat(route.first().longitude, route.first().latitude)).apply {
            addStringProperty("color", "#16A34A")
            addStringProperty("label", "A")
        }
        markers += Feature.fromGeometry(Point.fromLngLat(route.last().longitude, route.last().latitude)).apply {
            addStringProperty("color", "#DC2626")
            addStringProperty("label", "B")
        }
    }
    markerSource.setGeoJson(FeatureCollection.fromFeatures(markers))
    if (route.isEmpty()) {
        style.getSourceAs<GeoJsonSource>(VEHICLE_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    }
}

private fun drawVehicle(style: Style, position: Position) {
    style.getSourceAs<GeoJsonSource>(VEHICLE_SOURCE)?.setGeoJson(
        Feature.fromGeometry(Point.fromLngLat(position.longitude, position.latitude)).apply {
            addNumberProperty("course", position.course)
        },
    )
}

private fun fitRoute(map: MapLibreMap, route: List<Position>) {
    when {
        route.isEmpty() -> Unit
        route.size == 1 -> map.easeCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(route[0].latitude, route[0].longitude), 14.0),
            400,
        )
        else -> {
            val builder = LatLngBounds.Builder()
            route.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
            map.easeCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 60), 400)
        }
    }
}
