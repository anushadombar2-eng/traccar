package com.fleettrack.manager.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.ShareToken
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.core.model.speedText
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.ActionButton
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.InfoRow
import com.fleettrack.manager.ui.components.MiniStat
import com.fleettrack.manager.ui.components.QuickAction
import com.fleettrack.manager.ui.components.StateBadge
import com.fleettrack.manager.ui.components.dial
import com.fleettrack.manager.ui.components.driverName
import com.fleettrack.manager.ui.components.driverPhone
import com.fleettrack.manager.ui.components.navigateTo
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import com.fleettrack.manager.core.model.distanceText
import com.fleettrack.manager.core.model.formatDuration
import com.fleettrack.manager.core.model.fuelReading
import com.fleettrack.manager.core.model.fuelText
import com.fleettrack.manager.ui.components.sinceText
import androidx.compose.ui.res.stringResource
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.vehicleState
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
fun VehicleDetailScreen(
    viewModel: AppViewModel,
    deviceId: Long,
    onBack: () -> Unit,
    onHistory: (Long) -> Unit,
    onCommands: (Long) -> Unit,
    onFuel: (Long) -> Unit,
    onShowOnMap: (Long) -> Unit,
) {
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val device = devices[deviceId]
    val position = positions[deviceId]
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var shareLink by remember { mutableStateOf<String?>(null) }
    var sharing by remember { mutableStateOf(false) }
    var shareError by remember { mutableStateOf<String?>(null) }
    var engineAction by remember { mutableStateOf<String?>(null) }
    var engineMessage by remember { mutableStateOf<String?>(null) }
    val drivers by viewModel.drivers.collectAsState()
    val todaySummary by viewModel.todaySummary.collectAsState()
    val user by viewModel.user.collectAsState()
    val today = todaySummary[deviceId]
    val speedUnit = settings?.speedUnit ?: "kmh"
    val distanceUnit = settings?.distanceUnit ?: "km"
    val canControl = user?.readonly == false && user?.deviceReadonly == false
    val rules by viewModel.notifications.collectAsState()
    val parkingOn = deviceId in com.fleettrack.manager.ui.parkingVehicles(rules)
    var parkingBusy by remember { mutableStateOf(false) }

    LaunchedEffect(deviceId) { if (today == null) viewModel.loadToday() }

    if (device == null) {
        FleetScreen(title = stringResource(R.string.vehicle), navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
        }) { padding ->
            Text(stringResource(R.string.vehicle_not_found), modifier = Modifier.padding(padding).padding(24.dp))
        }
        return
    }

    val phone = driverPhone(device, position, drivers)
    val onText = stringResource(R.string.on)
    val offText = stringResource(R.string.off)
    val shareTitle = stringResource(R.string.share_vehicle)

    var shareHoursDialog by remember { mutableStateOf(false) }
    val createShare: (Long) -> Unit = { hours ->
        sharing = true
        shareError = null
        scope.launch {
            runCatching {
                val expiration = Instant.now().plusSeconds(hours * 3600).toString()
                val token = viewModel.api.postForm<ShareToken>(
                    "api/share/device",
                    mapOf("deviceId" to deviceId.toString(), "expiration" to expiration),
                )
                val base = (settings?.serverUrl ?: "").trimEnd('/')
                shareLink = "$base/?token=${token.token}"
            }.onFailure { shareError = it.message }
            sharing = false
        }
    }
    val share = { shareHoursDialog = true }

    FleetScreen(
        title = device.name,
        subtitle = device.uniqueId,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
        },
        actions = {
            IconButton(onClick = { onShowOnMap(deviceId) }) {
                Icon(Icons.Default.Map, contentDescription = stringResource(R.string.tab_map))
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val state = vehicleState(device, position)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StateBadge(state)
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.updated_since, sinceText(device.lastUpdate ?: position?.fixTime)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(stringResource(R.string.speed), position?.let { speedText(it.speed, speedUnit) } ?: "—", Modifier.weight(1f))
                StatCard(stringResource(R.string.battery), Attr.double(position?.attributes ?: emptyMap(), "batteryLevel")?.let { "${it.toInt()}%" } ?: "—", Modifier.weight(1f))
                StatCard(stringResource(R.string.ignition), Attr.bool(position?.attributes ?: emptyMap(), "ignition")?.let { if (it) onText else offText } ?: "—", Modifier.weight(1f))
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.today), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        MiniStat(stringResource(R.string.distance), today?.let { distanceText(it.distance, distanceUnit) } ?: "—", Modifier.weight(1f))
                        MiniStat(stringResource(R.string.top_speed), today?.let { speedText(it.maxSpeed, speedUnit) } ?: "—", Modifier.weight(1f))
                        MiniStat(stringResource(R.string.engine_on), today?.let { formatDuration(it.engineHours) } ?: "—", Modifier.weight(1f))
                        MiniStat(stringResource(R.string.fuel), fuelText(fuelReading(position)), Modifier.weight(1f))
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                        QuickAction(Icons.Default.History, stringResource(R.string.history), { onHistory(deviceId) }, modifier = Modifier.weight(1f))
                        QuickAction(Icons.Default.LocalGasStation, stringResource(R.string.fuel), { onFuel(deviceId) }, modifier = Modifier.weight(1f))
                        QuickAction(Icons.Default.Directions, stringResource(R.string.navigate), {
                            if (position != null) navigateTo(context, position.latitude, position.longitude, device.name)
                        }, modifier = Modifier.weight(1f))
                        QuickAction(Icons.Default.Share, stringResource(R.string.share), { share() }, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                        QuickAction(Icons.Default.Send, stringResource(R.string.command), { onCommands(deviceId) }, modifier = Modifier.weight(1f))
                        if (phone != null) {
                            QuickAction(Icons.Default.Call, stringResource(R.string.call_driver), { dial(context, phone) }, color = FleetGreen, modifier = Modifier.weight(1f))
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (canControl) {
                            QuickAction(Icons.Default.Lock, stringResource(R.string.stop_engine), { engineAction = "engineStop" }, color = FleetRed, modifier = Modifier.weight(1f))
                            QuickAction(Icons.Default.LockOpen, stringResource(R.string.start_engine), { engineAction = "engineResume" }, color = FleetGreen, modifier = Modifier.weight(1f))
                        } else {
                            Spacer(Modifier.weight(2f))
                        }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocalParking, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.parking_mode), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(if (parkingOn) R.string.parking_on_body else R.string.parking_off_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (parkingBusy) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        Switch(
                            checked = parkingOn,
                            enabled = canControl,
                            onCheckedChange = { on ->
                                parkingBusy = true
                                scope.launch {
                                    runCatching { viewModel.setParkingMode(deviceId, on) }
                                        .onFailure { engineMessage = context.getString(R.string.command_failed, it.message ?: "") }
                                    parkingBusy = false
                                }
                            },
                        )
                    }
                }
            }
            if (engineMessage != null) {
                Text(engineMessage!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            val driver = driverName(position, drivers)
            if (driver != null) {
                InfoRow(stringResource(R.string.driver), driver)
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow(stringResource(R.string.status), device.status.replaceFirstChar { it.uppercase() })
                    InfoRow(stringResource(R.string.last_update), formatTime(device.lastUpdate))
                    InfoRow(stringResource(R.string.fix_time), formatTime(position?.fixTime))
                    InfoRow(stringResource(R.string.address), position?.address ?: "—")
                    InfoRow(stringResource(R.string.phone), device.phone ?: "—")
                    InfoRow(stringResource(R.string.model), device.model ?: "—")
                    InfoRow(stringResource(R.string.protocol), position?.protocol ?: "—")
                }
            }
            Text(stringResource(R.string.sensors), style = MaterialTheme.typography.titleMedium)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    val sensors = position?.attributes?.filterKeys { it != "driverUniqueId" }.orEmpty()
                    if (sensors.isEmpty()) {
                        Text(stringResource(R.string.no_sensor_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        sensors.forEach { (key, value) ->
                            InfoRow(key, value.toString().trim('"'))
                        }
                    }
                }
            }
            if (shareError != null) {
                Text(shareError!!, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    engineAction?.let { action ->
        val stopping = action == "engineStop"
        val stopSent = stringResource(R.string.engine_stop_sent)
        val startSent = stringResource(R.string.engine_start_sent)
        AlertDialog(
            onDismissRequest = { engineAction = null },
            title = { Text(if (stopping) stringResource(R.string.stop_engine_q) else stringResource(R.string.start_engine_q)) },
            text = {
                Text(
                    if (stopping) {
                        stringResource(R.string.stop_engine_body, device.name)
                    } else {
                        stringResource(R.string.start_engine_body, device.name)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    engineAction = null
                    scope.launch {
                        engineMessage = runCatching { viewModel.sendCommand(deviceId, action) }
                            .fold(
                                onSuccess = { if (stopping) stopSent else startSent },
                                onFailure = { context.getString(R.string.command_failed, it.message ?: "") },
                            )
                    }
                }) { Text(if (stopping) stringResource(R.string.stop_engine) else stringResource(R.string.start_engine), color = if (stopping) FleetRed else FleetGreen) }
            },
            dismissButton = { TextButton(onClick = { engineAction = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (shareHoursDialog) {
        AlertDialog(
            onDismissRequest = { shareHoursDialog = false },
            title = { Text(stringResource(R.string.share_live_location)) },
            text = {
                Column {
                    Text(stringResource(R.string.share_how_long), style = MaterialTheme.typography.bodySmall)
                    listOf(1L to R.string.share_1h, 8L to R.string.share_8h, 24L to R.string.share_24h, 168L to R.string.share_7d).forEach { (hours, label) ->
                        TextButton(onClick = { shareHoursDialog = false; createShare(hours) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(label))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { shareHoursDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (sharing) {
        Dialog(onDismissRequest = {}) {
            Card { Text(stringResource(R.string.creating_share_link), modifier = Modifier.padding(24.dp)) }
        }
    }

    if (shareLink != null) {
        Dialog(onDismissRequest = { shareLink = null }) {
            Card {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.share_vehicle), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    Image(
                        bitmap = qrBitmap(shareLink!!).asImageBitmap(),
                        contentDescription = stringResource(R.string.share_vehicle),
                        modifier = Modifier.size(220.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(shareLink!!, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            val message = context.getString(R.string.share_message, device.name, shareLink!!)
                            val whatsapp = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                setPackage("com.whatsapp")
                                putExtra(Intent.EXTRA_TEXT, message)
                            }
                            runCatching { context.startActivity(whatsapp) }.onFailure {
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, message) },
                                        shareTitle,
                                    ),
                                )
                            }
                        }) { Text("WhatsApp") }
                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(shareLink!!)) }) {
                            Text(stringResource(R.string.copy))
                        }
                        Button(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, context.getString(R.string.share_message, device.name, shareLink!!))
                            }
                            context.startActivity(Intent.createChooser(intent, shareTitle))
                        }) { Text(stringResource(R.string.share)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun qrBitmap(content: String): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 512, 512)
    val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    for (x in 0 until 512) {
        for (y in 0 until 512) {
            bitmap.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
        }
    }
    return bitmap
}