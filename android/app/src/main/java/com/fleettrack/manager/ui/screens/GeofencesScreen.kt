package com.fleettrack.manager.ui.screens

import android.content.Context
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.Geofence
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.theme.FleetBlue
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val ZONES_SOURCE = "zones"
private const val PREVIEW_SOURCE = "zone-preview"
private const val VEHICLES_SOURCE = "zone-vehicles"
private const val EARTH_RADIUS = 6_371_000.0
private const val MIN_RADIUS = 50f
private const val MAX_RADIUS = 5000f

/** A geofence shape parsed from Traccar's WKT area (coordinates are latitude first). */
private sealed interface Shape {
    data class Circle(val center: LatLng, val radius: Double) : Shape
    data class Area(val points: List<LatLng>) : Shape
}

private fun parseArea(area: String): Shape? {
    val numbers = Regex("-?\\d+(?:\\.\\d+)?").findAll(area).map { it.value.toDouble() }.toList()
    val text = area.trim().uppercase()
    return when {
        text.startsWith("CIRCLE") && numbers.size >= 3 -> Shape.Circle(LatLng(numbers[0], numbers[1]), numbers[2])
        (text.startsWith("POLYGON") || text.startsWith("LINESTRING")) && numbers.size >= 6 ->
            Shape.Area(numbers.chunked(2).filter { it.size == 2 }.map { LatLng(it[0], it[1]) })
        else -> null
    }
}

private fun distanceMeters(a: LatLng, b: LatLng): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS * atan2(sqrt(h), sqrt(1 - h))
}

private fun contains(shape: Shape, point: LatLng): Boolean = when (shape) {
    is Shape.Circle -> distanceMeters(shape.center, point) <= shape.radius
    is Shape.Area -> {
        // Ray casting; fine for the small polygons used as geofences.
        var inside = false
        val pts = shape.points
        var j = pts.lastIndex
        for (i in pts.indices) {
            val (yi, xi) = pts[i].latitude to pts[i].longitude
            val (yj, xj) = pts[j].latitude to pts[j].longitude
            if ((yi > point.latitude) != (yj > point.latitude) &&
                point.longitude < (xj - xi) * (point.latitude - yi) / (yj - yi) + xi
            ) {
                inside = !inside
            }
            j = i
        }
        inside
    }
}

private fun circlePoints(center: LatLng, radius: Double, steps: Int = 64): List<Point> {
    val lat = Math.toRadians(center.latitude)
    val lon = Math.toRadians(center.longitude)
    val d = radius / EARTH_RADIUS
    return (0..steps).map { step ->
        val bearing = 2 * PI * step / steps
        val pLat = asin(sin(lat) * cos(d) + cos(lat) * sin(d) * cos(bearing))
        val pLon = lon + atan2(sin(bearing) * sin(d) * cos(lat), cos(d) - sin(lat) * sin(pLat))
        Point.fromLngLat(Math.toDegrees(pLon), Math.toDegrees(pLat))
    }
}

private fun shapeFeature(shape: Shape, name: String, highlighted: Boolean): Feature {
    val ring = when (shape) {
        is Shape.Circle -> circlePoints(shape.center, shape.radius)
        is Shape.Area -> (shape.points + shape.points.first()).map { Point.fromLngLat(it.longitude, it.latitude) }
    }
    return Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))).apply {
        addStringProperty("name", name)
        addBooleanProperty("highlighted", highlighted)
    }
}

private fun radiusText(meters: Float): String =
    if (meters >= 1000) String.format("%.1f km", meters / 1000) else "${meters.roundToInt()} m"

/** Editor state: null id means a new zone. */
private data class ZoneDraft(val id: Long?, val name: String, val radius: Float)

@Composable
fun GeofencesScreen(viewModel: AppViewModel) {
    val geofences by viewModel.geofences.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var draft by remember { mutableStateOf<ZoneDraft?>(null) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Geofence?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var radius by remember { mutableFloatStateOf(300f) }
    var styleReady by remember { mutableStateOf(false) }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    val currentDraft by androidx.compose.runtime.rememberUpdatedState(draft)
    val currentRadius by androidx.compose.runtime.rememberUpdatedState(radius)

    val shapes = geofences.mapNotNull { geofence -> parseArea(geofence.area)?.let { geofence to it } }
    val insideCounts = shapes.associate { (geofence, shape) ->
        geofence.id to positions.values.count { devices.containsKey(it.deviceId) && contains(shape, LatLng(it.latitude, it.longitude)) }
    }

    val mapView = remember { ZoneMapView(context).apply { onCreate(null) } }
    DisposableEffect(Unit) {
        mapView.onStart(); mapView.onResume()
        onDispose { mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }

    // Keeps the dashed preview circle at the map centre while a zone is being edited.
    fun updatePreview(map: MapLibreMap) {
        map.getStyle { style ->
            val source = style.getSourceAs<GeoJsonSource>(PREVIEW_SOURCE) ?: return@getStyle
            val center = map.cameraPosition.target
            if (currentDraft == null || center == null) {
                source.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            } else {
                source.setGeoJson(shapeFeature(Shape.Circle(center, currentRadius.toDouble()), "", true))
            }
        }
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { map ->
            map.uiSettings.isLogoEnabled = false
            map.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) { style ->
                setupZoneLayers(style)
                map.addOnCameraMoveListener { updatePreview(map) }
                mapRef = map
                styleReady = true
            }
        }
    }

    LaunchedEffect(styleReady, geofences, selectedId, positions) {
        if (!styleReady) return@LaunchedEffect
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                style.getSourceAs<GeoJsonSource>(ZONES_SOURCE)?.setGeoJson(
                    FeatureCollection.fromFeatures(shapes.map { (geofence, shape) -> shapeFeature(shape, geofence.name, geofence.id == selectedId) }),
                )
                style.getSourceAs<GeoJsonSource>(VEHICLES_SOURCE)?.setGeoJson(
                    FeatureCollection.fromFeatures(
                        positions.values.filter { devices.containsKey(it.deviceId) }.map {
                            Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude))
                        },
                    ),
                )
            }
        }
    }

    // Fit all zones (or vehicles when there are none) once the map is ready.
    LaunchedEffect(styleReady) {
        if (!styleReady) return@LaunchedEffect
        mapView.getMapAsync { map -> fitZones(map, shapes.map { it.second }, positions.values) }
    }

    LaunchedEffect(mapRef, draft, radius) {
        mapRef?.let { updatePreview(it) }
    }

    fun startEditing(geofence: Geofence?) {
        error = null
        val shape = geofence?.let { parseArea(it.area) }
        val circle = shape as? Shape.Circle
        radius = circle?.radius?.toFloat()?.coerceIn(MIN_RADIUS, MAX_RADIUS) ?: 300f
        draft = ZoneDraft(geofence?.id, geofence?.name ?: "", radius)
        val target = circle?.center
            ?: positions.values.firstOrNull { devices.containsKey(it.deviceId) }?.let { LatLng(it.latitude, it.longitude) }
        if (target != null) {
            mapView.getMapAsync { map -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 15.0), 500) }
        }
    }

    fun save(name: String) {
        val current = draft ?: return
        saving = true
        error = null
        scope.launch {
            runCatching {
                val target = mapRef?.cameraPosition?.target ?: error("Map not ready")
                val area = String.format(java.util.Locale.US, "CIRCLE (%.6f %.6f, %.0f)", target.latitude, target.longitude, radius)
                if (current.id == null) {
                    val created = viewModel.api.post<Geofence>(
                        "api/geofences",
                        mapOf("name" to name, "area" to area, "attributes" to emptyMap<String, String>()),
                    )
                    // Link the zone to every vehicle so enter and exit events are produced.
                    devices.keys.forEach { id ->
                        runCatching {
                            viewModel.api.post<JsonElement>("api/permissions", mapOf("deviceId" to id, "geofenceId" to created.id))
                        }
                    }
                } else {
                    val full = viewModel.api.get<JsonObject>("api/geofences/${current.id}")
                    viewModel.api.put<JsonObject>(
                        "api/geofences/${current.id}",
                        JsonObject(full + mapOf("name" to kotlinx.serialization.json.JsonPrimitive(name), "area" to kotlinx.serialization.json.JsonPrimitive(area))),
                    )
                }
            }.onSuccess {
                draft = null
                viewModel.refresh()
            }.onFailure { error = it.message }
            saving = false
        }
    }

    androidx.activity.compose.BackHandler(enabled = draft != null) { draft = null }

    val editing = draft
    FleetScreen(
        title = stringResource(if (editing == null) R.string.more_geofences else if (editing.id == null) R.string.new_zone else R.string.edit_zone),
        subtitle = if (editing == null) stringResource(R.string.zones_count, geofences.size) else stringResource(R.string.zone_editor_hint),
        navigationIcon = if (editing == null) null else {
            { IconButton(onClick = { draft = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(if (editing == null) 0.9f else 1f)) {
                AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
                if (editing != null) {
                    Icon(
                        Icons.Default.Place,
                        contentDescription = null,
                        tint = FleetBlue,
                        modifier = Modifier.align(Alignment.Center).size(40.dp).padding(bottom = 20.dp),
                    )
                } else {
                    ExtendedFloatingActionButton(
                        onClick = { startEditing(null) },
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.add_zone)) },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                    )
                }
            }
            if (editing != null) {
                ZoneEditor(
                    initialName = editing.name,
                    radius = radius,
                    onRadius = { radius = it },
                    vehicles = devices.values.mapNotNull { device -> positions[device.id]?.let { device.name to it } },
                    onVehicle = { position ->
                        mapView.getMapAsync { map ->
                            map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(position.latitude, position.longitude), 15.0), 500)
                        }
                    },
                    saving = saving,
                    error = error,
                    onCancel = { draft = null },
                    onSave = { save(it) },
                )
            } else if (geofences.isEmpty()) {
                Box(Modifier.weight(1f)) {
                    EmptyState(stringResource(R.string.no_zones), stringResource(R.string.no_zones_body), Icons.Default.Place)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(geofences, key = { it.id }) { geofence ->
                        val shape = parseArea(geofence.area)
                        val inside = insideCounts[geofence.id] ?: 0
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedId = geofence.id
                                if (shape != null) mapView.getMapAsync { map -> fitZones(map, listOf(shape), emptyList()) }
                            },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).background(FleetBlue.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Place, contentDescription = null, tint = FleetBlue)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(geofence.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        when (shape) {
                                            is Shape.Circle -> stringResource(R.string.zone_circle, radiusText(shape.radius.toFloat()))
                                            is Shape.Area -> stringResource(R.string.zone_area)
                                            null -> geofence.area.take(40)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(" $inside", style = MaterialTheme.typography.labelLarge)
                                }
                                if (shape is Shape.Circle) {
                                    IconButton(onClick = { startEditing(geofence) }) {
                                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit))
                                    }
                                }
                                IconButton(onClick = { deleting = geofence }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                    item {
                        Text(
                            stringResource(R.string.zone_alert_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }

    deleting?.let { geofence ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_zone_q)) },
            text = { Text(geofence.name) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        runCatching { viewModel.api.delete("api/geofences/${geofence.id}") }.onFailure { error = it.message }
                        viewModel.refresh()
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ZoneEditor(
    initialName: String,
    radius: Float,
    onRadius: (Float) -> Unit,
    vehicles: List<Pair<String, Position>>,
    onVehicle: (Position) -> Unit,
    saving: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            label = { Text(stringResource(R.string.zone_name)) },
            placeholder = { Text(stringResource(R.string.zone_name_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.radius), style = MaterialTheme.typography.labelLarge)
            Slider(
                value = radius,
                onValueChange = { onRadius((it / 10).roundToInt() * 10f) },
                valueRange = MIN_RADIUS..MAX_RADIUS,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            Text(radiusText(radius), fontWeight = FontWeight.Bold)
        }
        if (vehicles.isNotEmpty()) {
            Text(stringResource(R.string.center_on_vehicle), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                vehicles.sortedBy { it.first.lowercase() }.forEach { (vehicleName, position) ->
                    AssistChip(
                        onClick = { onVehicle(position) },
                        label = { Text(vehicleName) },
                        leadingIcon = { Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.cancel)) }
            Button(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank() && !saving, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.save))
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private class ZoneMapView(context: Context) : MapView(context)

private fun setupZoneLayers(style: Style) {
    style.addSource(GeoJsonSource(ZONES_SOURCE))
    style.addSource(GeoJsonSource(PREVIEW_SOURCE))
    style.addSource(GeoJsonSource(VEHICLES_SOURCE))
    style.addLayer(
        FillLayer("zones-fill", ZONES_SOURCE).withProperties(
            PropertyFactory.fillColor(
                Expression.switchCase(
                    Expression.eq(Expression.get("highlighted"), Expression.literal(true)), Expression.color(0x552563EB),
                    Expression.color(0x332563EB),
                ),
            ),
        ),
    )
    style.addLayer(
        LineLayer("zones-line", ZONES_SOURCE).withProperties(
            PropertyFactory.lineColor("#2563EB"),
            PropertyFactory.lineWidth(Expression.switchCase(Expression.eq(Expression.get("highlighted"), Expression.literal(true)), Expression.literal(3f), Expression.literal(1.5f))),
        ),
    )
    style.addLayer(
        SymbolLayer("zones-label", ZONES_SOURCE).withProperties(
            PropertyFactory.textField(Expression.get("name")),
            PropertyFactory.textSize(12f),
            PropertyFactory.textColor("#1E3A8A"),
            PropertyFactory.textHaloColor("#FFFFFF"),
            PropertyFactory.textHaloWidth(1.5f),
        ),
    )
    style.addLayer(
        FillLayer("preview-fill", PREVIEW_SOURCE).withProperties(
            PropertyFactory.fillColor(android.graphics.Color.argb(0x33, 0x16, 0xA3, 0x4A)),
        ),
    )
    style.addLayer(
        LineLayer("preview-line", PREVIEW_SOURCE).withProperties(
            PropertyFactory.lineColor("#16A34A"),
            PropertyFactory.lineWidth(2.5f),
            PropertyFactory.lineDasharray(arrayOf(2f, 1.5f)),
        ),
    )
    style.addLayer(
        CircleLayer("zone-vehicles-layer", VEHICLES_SOURCE).withProperties(
            PropertyFactory.circleColor("#0F172A"),
            PropertyFactory.circleRadius(5f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(1.5f),
        ),
    )
}

private fun fitZones(map: MapLibreMap, shapes: List<Shape>, vehicles: Collection<Position>) {
    val points = mutableListOf<LatLng>()
    shapes.forEach { shape ->
        when (shape) {
            is Shape.Circle -> circlePoints(shape.center, shape.radius, 8).forEach { points += LatLng(it.latitude(), it.longitude()) }
            is Shape.Area -> points += shape.points
        }
    }
    if (points.isEmpty()) vehicles.forEach { points += LatLng(it.latitude, it.longitude) }
    when {
        points.isEmpty() -> Unit
        points.size == 1 -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(points[0], 14.0), 500)
        else -> {
            val builder = LatLngBounds.Builder()
            points.forEach { builder.include(it) }
            runCatching { map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 80), 500) }
        }
    }
}
