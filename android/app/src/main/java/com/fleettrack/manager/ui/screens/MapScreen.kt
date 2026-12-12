package com.fleettrack.manager.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.VehicleState
import com.fleettrack.manager.core.model.fuelReading
import com.fleettrack.manager.core.model.fuelText
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.core.model.vehicleState
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.MiniStat
import com.fleettrack.manager.ui.components.QuickAction
import com.fleettrack.manager.ui.components.StateBadge
import com.fleettrack.manager.ui.components.StatusDot
import com.fleettrack.manager.ui.components.navigateTo
import com.fleettrack.manager.ui.components.sinceText
import com.fleettrack.manager.ui.components.stateColor
import com.fleettrack.manager.ui.theme.FleetGreen
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val SOURCE_ID = "fleet-positions"
private const val CIRCLE_LAYER = "fleet-markers"
private const val ARROW_LAYER = "fleet-arrows"
private const val LABEL_LAYER = "fleet-labels"
private const val ARROW_IMAGE = "fleet-arrow"

/**
 * Full-screen live map: search and state filters on top, markers coloured by
 * state with heading arrows on moving vehicles, and a swipeable row of
 * vehicle cards at the bottom. Tapping a marker selects its card and the other
 * way round. Follow keeps the selected vehicle centred as it moves.
 */
@Composable
fun MapScreen(
    viewModel: AppViewModel,
    onVehicleClick: (Long) -> Unit,
    onHistory: (Long) -> Unit,
) {
    val context = LocalContext.current
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val connected by viewModel.connected.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val focusRequest by viewModel.mapFocus.collectAsState()
    val speedUnit = settings?.speedUnit ?: "kmh"
    val scope = rememberCoroutineScope()

    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var followId by rememberSaveable { mutableStateOf<Long?>(null) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var keyword by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var styleDialog by remember { mutableStateOf(false) }

    val states = devices.values.associate { it.id to vehicleState(it, positions[it.id]) }
    val visible = devices.values
        .filter { positions[it.id] != null }
        .filter { filter == null || states[it.id]?.name == filter }
        .filter { keyword.isBlank() || it.name.contains(keyword, true) || it.uniqueId.contains(keyword, true) }
        .sortedWith(compareBy({ states[it.id]?.ordinal ?: 99 }, { it.name.lowercase() }))
    val visibleIds = visible.map { it.id }.toSet()

    val mapView = remember { FleetMapView(context).apply { onCreate(null) } }
    val listState = rememberLazyListState()

    // The map click listener is registered once; read the latest data through these.
    val currentDevices by rememberUpdatedState(devices)
    val currentPositions by rememberUpdatedState(positions)
    val currentVisible by rememberUpdatedState(visibleIds)

    DisposableEffect(Unit) {
        mapView.onStart()
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    val styleUrl = when (settings?.mapStyle ?: "liberty") {
        "dark" -> "https://tiles.openfreemap.org/styles/dark"
        "positron" -> "https://tiles.openfreemap.org/styles/positron"
        else -> "https://tiles.openfreemap.org/styles/liberty"
    }

    LaunchedEffect(Unit) {
        mapView.getMapAsync { map ->
            map.uiSettings.isCompassEnabled = true
            map.uiSettings.isAttributionEnabled = true
            map.uiSettings.isLogoEnabled = false
            map.addOnMapClickListener { point ->
                val tapped = findTappedDevice(
                    map,
                    point.latitude,
                    point.longitude,
                    currentPositions.filterKeys { it in currentVisible && currentDevices.containsKey(it) },
                )
                selectedId = tapped
                if (tapped == null) followId = null
                tapped != null
            }
            // Stop following when the user pans the map by hand.
            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) followId = null
            }
        }
    }

    LaunchedEffect(styleUrl) {
        mapView.getMapAsync { map ->
            map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
                setupLayers(style)
                updateSource(style, currentDevices, currentPositions, currentVisible, selectedId)
                if (selectedId == null) fitAll(map, currentPositions.filterKeys { it in currentVisible }.values)
            }
        }
    }

    LaunchedEffect(devices, positions, visibleIds, selectedId) {
        mapView.getMapAsync { map ->
            map.getStyle { style -> updateSource(style, devices, positions, visibleIds, selectedId) }
            val follow = followId?.let { positions[it] }
            if (follow != null) {
                map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(follow.latitude, follow.longitude)), 800)
            }
        }
    }

    // Center on a vehicle when it gets selected and bring its card into view.
    LaunchedEffect(selectedId) {
        val id = selectedId ?: return@LaunchedEffect
        val position = positions[id] ?: return@LaunchedEffect
        mapView.getMapAsync { map ->
            val zoom = maxOf(map.cameraPosition.zoom, 14.0)
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(position.latitude, position.longitude), zoom), 600)
        }
        val index = visible.indexOfFirst { it.id == id }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    // "Show on map" from another screen.
    LaunchedEffect(focusRequest) {
        val id = focusRequest ?: return@LaunchedEffect
        filter = null
        keyword = ""
        selectedId = id
        followId = id
        viewModel.consumeMapFocus()
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Surface(shape = RoundedCornerShape(28.dp), shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (connected) FleetGreen else Color(0xFFDC2626), 9)
                    Spacer(Modifier.width(10.dp))
                    if (searching) {
                        TextField(
                            value = keyword,
                            onValueChange = { keyword = it },
                            placeholder = { Text(stringResource(R.string.search_vehicle)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { keyword = ""; searching = false }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                        }
                    } else {
                        Column(Modifier.weight(1f).clickable { searching = true }) {
                            Text(stringResource(R.string.tab_map), style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (connected) stringResource(R.string.live_on) else stringResource(R.string.reconnecting),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { searching = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search_vehicle))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StateFilterChip(stringResource(R.string.all), devices.size, MaterialTheme.colorScheme.primary, filter == null) {
                    filter = null
                }
                listOf(VehicleState.RUNNING, VehicleState.IDLE, VehicleState.STOPPED, VehicleState.OFFLINE).forEach { state ->
                    StateFilterChip(
                        stringResource(state.labelRes),
                        states.values.count { it == state },
                        stateColor(state),
                        filter == state.name,
                    ) { filter = if (filter == state.name) null else state.name }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (visible.isEmpty()) 16.dp else 196.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SmallFloatingActionButton(onClick = { styleDialog = true }, containerColor = MaterialTheme.colorScheme.surface) {
                Icon(Icons.Default.Layers, contentDescription = stringResource(R.string.map_layers))
            }
            SmallFloatingActionButton(
                onClick = {
                    followId = null
                    selectedId = null
                    mapView.getMapAsync { map -> fitAll(map, positions.filterKeys { it in visibleIds }.values) }
                },
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                Icon(Icons.Default.CenterFocusStrong, contentDescription = stringResource(R.string.show_all))
            }
        }

        if (visible.isNotEmpty()) {
            LazyRow(
                state = listState,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(visible, key = { _, device -> device.id }) { _, device ->
                    MapVehicleCard(
                        device = device,
                        position = positions[device.id],
                        state = states[device.id] ?: VehicleState.NO_DATA,
                        speedUnit = speedUnit,
                        selected = selectedId == device.id,
                        following = followId == device.id,
                        onSelect = { selectedId = device.id },
                        onDetails = { onVehicleClick(device.id) },
                        onHistory = { onHistory(device.id) },
                        onFollow = {
                            selectedId = device.id
                            followId = if (followId == device.id) null else device.id
                        },
                        onNavigate = {
                            positions[device.id]?.let { navigateTo(context, it.latitude, it.longitude, device.name) }
                        },
                    )
                }
            }
        }
    }

    if (styleDialog) {
        AlertDialog(
            onDismissRequest = { styleDialog = false },
            title = { Text(stringResource(R.string.map_style)) },
            text = {
                Column {
                    listOf(
                        "liberty" to R.string.map_streets,
                        "positron" to R.string.map_light,
                        "dark" to R.string.map_dark,
                    ).forEach { (key, label) ->
                        Text(
                            stringResource(label),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch { viewModel.store.updateMapStyle(key) }
                                    styleDialog = false
                                }
                                .padding(vertical = 12.dp),
                            color = if ((settings?.mapStyle ?: "liberty") == key) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { styleDialog = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun StateFilterChip(label: String, count: Int, color: Color, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        shadowElevation = 2.dp,
        color = if (selected) color else MaterialTheme.colorScheme.surface,
        border = if (selected) null else BorderStroke(1.dp, color.copy(alpha = 0.5f)),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .background(if (selected) Color.White.copy(alpha = 0.25f) else color.copy(alpha = 0.15f), CircleShape)
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            ) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) Color.White else color,
                )
            }
        }
    }
}

@Composable
private fun MapVehicleCard(
    device: Device,
    position: Position?,
    state: VehicleState,
    speedUnit: String,
    selected: Boolean,
    following: Boolean,
    onSelect: () -> Unit,
    onDetails: () -> Unit,
    onHistory: () -> Unit,
    onFollow: () -> Unit,
    onNavigate: () -> Unit,
) {
    Card(
        modifier = Modifier.width(300.dp).clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 8.dp else 3.dp),
        border = if (selected) BorderStroke(2.dp, stateColor(state)) else null,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(R.string.updated_since, sinceText(device.lastUpdate ?: position?.fixTime)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StateBadge(state)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                MiniStat(stringResource(R.string.speed), position?.let { speedText(it.speed, speedUnit) } ?: "—", Modifier.weight(1f))
                MiniStat(stringResource(R.string.fuel), fuelText(fuelReading(position)), Modifier.weight(1f))
            }
            Text(
                position?.address ?: String.format("%.5f, %.5f", position?.latitude ?: 0.0, position?.longitude ?: 0.0),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                QuickAction(Icons.Default.Info, stringResource(R.string.details), onDetails)
                QuickAction(Icons.Default.History, stringResource(R.string.history), onHistory)
                QuickAction(
                    if (following) Icons.Default.GpsFixed else Icons.Default.GpsNotFixed,
                    stringResource(if (following) R.string.following else R.string.follow),
                    onFollow,
                    color = if (following) FleetGreen else MaterialTheme.colorScheme.primary,
                )
                QuickAction(Icons.Default.Directions, stringResource(R.string.navigate), onNavigate)
            }
        }
    }
}

private class FleetMapView(context: Context) : MapView(context)

/** White navigation arrow pointing up, drawn on top of moving vehicles. */
private fun arrowBitmap(): Bitmap {
    val size = 48
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; style = Paint.Style.FILL }
    val path = Path().apply {
        moveTo(size / 2f, 6f)
        lineTo(size - 10f, size - 8f)
        lineTo(size / 2f, size - 17f)
        lineTo(10f, size - 8f)
        close()
    }
    canvas.drawPath(path, paint)
    return bitmap
}

private fun setupLayers(style: Style) {
    if (style.getImage(ARROW_IMAGE) == null) style.addImage(ARROW_IMAGE, arrowBitmap())
    if (style.getSource(SOURCE_ID) == null) style.addSource(GeoJsonSource(SOURCE_ID))
    if (style.getLayer(CIRCLE_LAYER) == null) {
        style.addLayer(
            CircleLayer(CIRCLE_LAYER, SOURCE_ID).withProperties(
                PropertyFactory.circleColor(Expression.get("color")),
                PropertyFactory.circleRadius(
                    Expression.switchCase(
                        Expression.eq(Expression.get("selected"), Expression.literal(true)), Expression.literal(14f),
                        Expression.eq(Expression.get("moving"), Expression.literal(true)), Expression.literal(11f),
                        Expression.literal(8f),
                    ),
                ),
                PropertyFactory.circleStrokeColor("#ffffff"),
                PropertyFactory.circleStrokeWidth(
                    Expression.switchCase(
                        Expression.eq(Expression.get("selected"), Expression.literal(true)), Expression.literal(4f),
                        Expression.literal(2f),
                    ),
                ),
            ),
        )
    }
    if (style.getLayer(ARROW_LAYER) == null) {
        style.addLayer(
            SymbolLayer(ARROW_LAYER, SOURCE_ID).withProperties(
                PropertyFactory.iconImage(ARROW_IMAGE),
                PropertyFactory.iconSize(0.32f),
                PropertyFactory.iconRotate(Expression.get("course")),
                PropertyFactory.iconRotationAlignment("map"),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ).withFilter(Expression.eq(Expression.get("moving"), Expression.literal(true))),
        )
    }
    if (style.getLayer(LABEL_LAYER) == null) {
        style.addLayer(
            SymbolLayer(LABEL_LAYER, SOURCE_ID).withProperties(
                PropertyFactory.textField(Expression.get("title")),
                PropertyFactory.textSize(11.5f),
                PropertyFactory.textColor("#0f172a"),
                PropertyFactory.textHaloColor("#ffffff"),
                PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textOffset(arrayOf(0f, 1.9f)),
                PropertyFactory.textAllowOverlap(false),
                PropertyFactory.textOptional(true),
            ),
        )
    }
}

private fun updateSource(
    style: Style,
    devices: Map<Long, Device>,
    positions: Map<Long, Position>,
    visibleIds: Set<Long>,
    selectedId: Long?,
) {
    val source = style.getSourceAs<GeoJsonSource>(SOURCE_ID) ?: return
    val features = positions.values.mapNotNull { position ->
        val device = devices[position.deviceId] ?: return@mapNotNull null
        if (position.deviceId !in visibleIds) return@mapNotNull null
        val state = vehicleState(device, position)
        Feature.fromGeometry(Point.fromLngLat(position.longitude, position.latitude)).apply {
            addStringProperty("color", String.format("#%06X", 0xFFFFFF and stateColor(state).toArgb()))
            addStringProperty("title", device.name)
            addStringProperty("id", device.id.toString())
            addNumberProperty("course", position.course)
            addBooleanProperty("moving", state == VehicleState.RUNNING)
            addBooleanProperty("selected", device.id == selectedId)
        }
    }
    source.setGeoJson(FeatureCollection.fromFeatures(features))
}

private fun findTappedDevice(
    map: MapLibreMap,
    latitude: Double,
    longitude: Double,
    positions: Map<Long, Position>,
): Long? {
    val tap = map.projection.toScreenLocation(LatLng(latitude, longitude))
    var bestId: Long? = null
    var bestDistance = 60.0
    positions.values.forEach { position ->
        val point = map.projection.toScreenLocation(LatLng(position.latitude, position.longitude))
        val distance = Math.hypot((point.x - tap.x).toDouble(), (point.y - tap.y).toDouble())
        if (distance < bestDistance) {
            bestDistance = distance
            bestId = position.deviceId
        }
    }
    return bestId
}

private fun fitAll(map: MapLibreMap, points: Collection<Position>) {
    if (points.isEmpty()) return
    if (points.size == 1) {
        val point = points.first()
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.latitude, point.longitude), 14.0))
        return
    }
    val builder = LatLngBounds.Builder()
    points.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
    // Leave room for the search bar on top and the vehicle cards at the bottom.
    map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 140, 260, 140, 330))
}
