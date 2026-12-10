package com.fleettrack.manager.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Layers
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.VehicleCard
import com.fleettrack.manager.ui.theme.FleetGray
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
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
private const val LABEL_LAYER = "fleet-labels"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(viewModel: AppViewModel, onVehicleClick: (Long) -> Unit) {
    val context = LocalContext.current
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val connected by viewModel.connected.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var styleDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val mapView = remember { FleetMapView(context).apply { onCreate(null) } }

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

    LaunchedEffect(styleUrl) {
        mapView.getMapAsync { map ->
            map.setStyle(org.maplibre.android.maps.Style.Builder().fromUri(styleUrl)) { style ->
                setupLayers(style, devices, positions)
                map.addOnMapClickListener { point ->
                    val tapped = findTappedDevice(map, point.latitude, point.longitude, devices, positions)
                    selectedId = tapped
                    tapped != null
                }
            }
        }
    }

    LaunchedEffect(devices, positions, styleUrl) {
        mapView.getMapAsync { map ->
            map.getStyle { style -> updateSource(style, devices, positions) }
        }
    }

    FleetScreen(
        title = "Live map",
        subtitle = if (connected) "Live connection" else "Reconnecting…",
        actions = {
            IconButton(onClick = {
                mapView.getMapAsync { map -> fitAll(map, devices, positions) }
            }) {
                Icon(Icons.Default.CenterFocusStrong, contentDescription = "Fit all")
            }
            IconButton(onClick = { styleDialog = true }) {
                Icon(Icons.Default.Layers, contentDescription = "Map layers")
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        }
    }

    if (styleDialog) {
        AlertDialog(
            onDismissRequest = { styleDialog = false },
            title = { Text("Map style") },
            text = {
                Column {
                    listOf("liberty" to "Streets", "positron" to "Light", "dark" to "Dark").forEach { (key, label) ->
                        Text(
                            label,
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
            confirmButton = { TextButton(onClick = { styleDialog = false }) { Text("Close") } },
        )
    }

    val selected = selectedId?.let { devices[it] }
    if (selected != null) {
        ModalBottomSheet(onDismissRequest = { selectedId = null }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                VehicleCard(
                    device = selected,
                    position = positions[selected.id],
                    speedUnit = settings?.speedUnit ?: "kmh",
                    onClick = { onVehicleClick(selected.id); selectedId = null },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tap the card for sensors, history, commands and sharing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private class FleetMapView(context: Context) : MapView(context)

private fun setupLayers(
    style: org.maplibre.android.maps.Style,
    devices: Map<Long, Device>,
    positions: Map<Long, com.fleettrack.manager.core.model.Position>,
) {
    if (style.getSource(SOURCE_ID) == null) {
        style.addSource(GeoJsonSource(SOURCE_ID))
    }
    if (style.getLayer(CIRCLE_LAYER) == null) {
        val circles = CircleLayer(CIRCLE_LAYER, SOURCE_ID).withProperties(
            PropertyFactory.circleColor(Expression.get("color")),
            PropertyFactory.circleRadius(8f),
            PropertyFactory.circleStrokeColor("#ffffff"),
            PropertyFactory.circleStrokeWidth(2f),
        )
        style.addLayer(circles)
    }
    if (style.getLayer(LABEL_LAYER) == null) {
        val labels = SymbolLayer(LABEL_LAYER, SOURCE_ID).withProperties(
            PropertyFactory.textField("{title}"),
            PropertyFactory.textSize(11f),
            PropertyFactory.textColor("#1e293b"),
            PropertyFactory.textHaloColor("#ffffff"),
            PropertyFactory.textHaloWidth(1.2f),
            PropertyFactory.textOffset(arrayOf(0f, -1.8f)),
            PropertyFactory.textAllowOverlap(true),
        )
        style.addLayer(labels)
    }
    updateSource(style, devices, positions)
}

private fun updateSource(
    style: org.maplibre.android.maps.Style,
    devices: Map<Long, Device>,
    positions: Map<Long, com.fleettrack.manager.core.model.Position>,
) {
    val source = style.getSourceAs<GeoJsonSource>(SOURCE_ID) ?: return
    val features = positions.values.mapNotNull { position ->
        val device = devices[position.deviceId] ?: return@mapNotNull null
        val color = when (device.status) {
            "online" -> "#16A34A"
            "offline" -> "#DC2626"
            else -> "#94A3B8"
        }
        val title = "${device.name} · ${String.format("%.0f", position.speed * 1.852)} km/h"
        Feature.fromGeometry(Point.fromLngLat(position.longitude, position.latitude)).apply {
            addStringProperty("color", color)
            addStringProperty("title", title)
            addStringProperty("id", device.id.toString())
        }
    }
    source.setGeoJson(FeatureCollection.fromFeatures(features))
}

private fun findTappedDevice(
    map: MapLibreMap,
    latitude: Double,
    longitude: Double,
    devices: Map<Long, Device>,
    positions: Map<Long, com.fleettrack.manager.core.model.Position>,
): Long? {
    val tap = map.projection.toScreenLocation(LatLng(latitude, longitude))
    var bestId: Long? = null
    var bestDistance = 50.0
    positions.values.forEach { position ->
        if (!devices.containsKey(position.deviceId)) return@forEach
        val point = map.projection.toScreenLocation(LatLng(position.latitude, position.longitude))
        val distance = Math.hypot((point.x - tap.x).toDouble(), (point.y - tap.y).toDouble())
        if (distance < bestDistance) {
            bestDistance = distance
            bestId = position.deviceId
        }
    }
    return bestId
}

private fun fitAll(
    map: MapLibreMap,
    devices: Map<Long, Device>,
    positions: Map<Long, com.fleettrack.manager.core.model.Position>,
) {
    val points = positions.values.filter { devices.containsKey(it.deviceId) }
    if (points.isEmpty()) return
    val builder = LatLngBounds.Builder()
    points.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
    if (points.size == 1) {
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(points[0].latitude, points[0].longitude), 14.0))
    } else {
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 120))
    }
}