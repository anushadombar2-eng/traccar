package com.fleettrack.manager.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.StopItem
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatDuration
import com.fleettrack.manager.core.model.formatEventType
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.LoadingBox
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.time.Instant
import java.time.temporal.ChronoUnit

private const val ROUTE_SOURCE = "history-route"
private const val POINT_SOURCE = "history-point"

private data class Period(val label: String, val from: Instant, val to: Instant)

@Composable
fun HistoryScreen(viewModel: AppViewModel, deviceId: Long, onBack: () -> Unit) {
    val devices by viewModel.devices.collectAsState()
    val device = devices[deviceId]
    val settings by viewModel.settings.collectAsState(initial = null)
    val context = LocalContext.current

    var period by remember { mutableStateOf(todayPeriod()) }
    var periodMenu by remember { mutableStateOf(false) }
    var positions by remember { mutableStateOf<List<Position>>(emptyList()) }
    var stops by remember { mutableStateOf<List<StopItem>>(emptyList()) }
    var events by remember { mutableStateOf<List<GpsEvent>>(emptyList()) }
    var summary by remember { mutableStateOf<SummaryItem?>(null) }
    var loading by remember { mutableStateOf(false) }
    var index by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var tab by remember { mutableStateOf("stops") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var styleReady by remember { mutableStateOf(false) }

    val mapView = remember { HistoryMapView(context).apply { onCreate(null) } }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        mapView.onStart(); mapView.onResume()
        onDispose { mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }

    fun load() {
        loading = true
        errorMessage = null
        playing = false
        val params = listOf(
            "deviceId" to deviceId.toString(),
            "from" to period.from.toString(),
            "to" to period.to.toString(),
        )
        scope.launch {
            runCatching {
                val route = viewModel.api.get<List<Position>>("api/positions", params)
                val stopItems = viewModel.api.get<List<StopItem>>("api/reports/stops", params)
                val eventItems = viewModel.api.get<List<GpsEvent>>(
                    "api/reports/events",
                    params + listOf("type" to "allEvents"),
                )
                val summaries = viewModel.api.get<List<SummaryItem>>("api/reports/summary", params)
                positions = route
                stops = stopItems
                events = eventItems
                summary = summaries.firstOrNull()
                index = 0
            }.onFailure { errorMessage = it.message }
            loading = false
        }
    }

    LaunchedEffect(deviceId) { load() }

    LaunchedEffect(playing, index, speed, positions) {
        if (playing && positions.isNotEmpty()) {
            if (index >= positions.lastIndex) {
                playing = false
            } else {
                delay((500 / speed).toLong())
                index += 1
            }
        }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { map ->
            map.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) {
                styleReady = true
            }
        }
    }

    LaunchedEffect(styleReady, positions, index) {
        if (styleReady) {
            mapView.getMapAsync { map ->
                map.getStyle { style -> updateHistoryMap(map, style, positions, index) }
            }
        }
    }

    FleetScreen(
        title = "History",
        subtitle = device?.name,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
        },
        actions = {
            OutlinedButton(onClick = { periodMenu = true }) { Text(period.label) }
            DropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                listOf(todayPeriod(), yesterdayPeriod(), last7Period()).forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = { period = option; periodMenu = false; load() },
                    )
                }
            }
        },
    ) { padding ->
        if (loading && positions.isEmpty()) {
            LoadingBox()
            return@FleetScreen
        }
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(modifier = Modifier.fillMaxWidth().height(330.dp)) {
                AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
            }
            Card(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        SummaryStat("Distance", summary?.let { distanceText(it.distance, settings?.distanceUnit ?: "km") } ?: "—", Modifier.weight(1f))
                        SummaryStat("Top speed", summary?.let { speedText(it.maxSpeed, settings?.speedUnit ?: "kmh") } ?: "—", Modifier.weight(1f))
                        SummaryStat("Stops", stops.size.toString(), Modifier.weight(1f))
                        SummaryStat("Events", events.size.toString(), Modifier.weight(1f))
                    }
                    if (positions.isNotEmpty()) {
                        Slider(
                            value = index.toFloat(),
                            onValueChange = { index = it.toInt() },
                            valueRange = 0f..(positions.size - 1).toFloat(),
                        )
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            IconButton(onClick = { index = (index - 1).coerceAtLeast(0) }) {
                                Icon(Icons.Default.SkipPrevious, null)
                            }
                            IconButton(onClick = { playing = !playing }) {
                                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                            }
                            IconButton(onClick = { index = (index + 1).coerceAtMost(positions.lastIndex) }) {
                                Icon(Icons.Default.SkipNext, null)
                            }
                            Text(
                                "${index + 1}/${positions.size}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.weight(1f))
                            listOf(1f, 2f, 5f).forEach { value ->
                                Text(
                                    "${value.toInt()}x",
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp)
                                        .clickable { speed = value },
                                    color = if (speed == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (speed == value) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                        Text(
                            "${formatTime(positions[index].fixTime)} · ${speedText(positions[index].speed, settings?.speedUnit ?: "kmh")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (errorMessage != null) {
                        Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("No positions in this period", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilterChip(
                    selected = tab == "stops",
                    onClick = { tab = "stops" },
                    label = { Text("Stops") },
                )
                androidx.compose.material3.FilterChip(
                    selected = tab == "events",
                    onClick = { tab = "events" },
                    label = { Text("Events") },
                )
            }
            if (tab == "stops") {
                LazyColumn(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(stops) { index, stop ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(12.dp)) {
                                Text("P${index + 1} · ${formatDuration(stop.duration)}", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${formatTime(stop.startTime)} – ${formatTime(stop.endTime)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!stop.address.isNullOrBlank()) {
                                    Text(stop.address, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(events) { _, event ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(formatEventType(event.type), fontWeight = FontWeight.SemiBold)
                                Text(
                                    formatTime(event.eventTime),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

private fun todayPeriod() = Period("Today", Instant.now().truncatedTo(ChronoUnit.DAYS), Instant.now())
private fun yesterdayPeriod() = Period(
    "Yesterday",
    Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.DAYS),
    Instant.now().truncatedTo(ChronoUnit.DAYS),
)
private fun last7Period() = Period("Last 7 days", Instant.now().minus(7, ChronoUnit.DAYS), Instant.now())

private class HistoryMapView(context: Context) : MapView(context)

private fun updateHistoryMap(
    map: org.maplibre.android.maps.MapLibreMap,
    style: Style,
    positions: List<Position>,
    index: Int,
) {
    if (style.getSource(ROUTE_SOURCE) == null) {
        style.addSource(GeoJsonSource(ROUTE_SOURCE))
        style.addSource(GeoJsonSource(POINT_SOURCE))
        style.addLayer(
            LineLayer("history-line", ROUTE_SOURCE).withProperties(
                PropertyFactory.lineColor("#2563eb"),
                PropertyFactory.lineWidth(4f),
                PropertyFactory.lineCap(org.maplibre.android.style.layers.Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(org.maplibre.android.style.layers.Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            CircleLayer("history-point-layer", POINT_SOURCE).withProperties(
                PropertyFactory.circleColor("#16a34a"),
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleStrokeColor("#ffffff"),
                PropertyFactory.circleStrokeWidth(2f),
            ),
        )
    }
    val routeSource = style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)
    val pointSource = style.getSourceAs<GeoJsonSource>(POINT_SOURCE)
    if (positions.isNotEmpty()) {
        val line = LineString.fromLngLats(
            positions.map { Point.fromLngLat(it.longitude, it.latitude) },
        )
        routeSource?.setGeoJson(Feature.fromGeometry(line))
        val current = positions[index.coerceIn(0, positions.lastIndex)]
        pointSource?.setGeoJson(
            Feature.fromGeometry(Point.fromLngLat(current.longitude, current.latitude)),
        )
        if (positions.size > 1) {
            val builder = LatLngBounds.Builder()
            positions.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
            map.easeCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 80), 400)
        } else {
            map.easeCamera(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(positions[0].latitude, positions[0].longitude),
                    14.0,
                ),
                400,
            )
        }
    } else {
        routeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        pointSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    }
}