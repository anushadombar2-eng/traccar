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
import com.fleettrack.manager.ui.components.StatusChip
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

    if (device == null) {
        FleetScreen(title = "Vehicle", navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
        }) { padding ->
            Text("Vehicle not found", modifier = Modifier.padding(padding).padding(24.dp))
        }
        return
    }

    val share = {
        sharing = true
        shareError = null
        scope.launch {
            runCatching {
                val expiration = Instant.now().plusSeconds(7 * 86400).toString()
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

    FleetScreen(
        title = device.name,
        subtitle = device.uniqueId,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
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
            StatusChip(device.status, (position?.speed ?: 0.0) > 1.0)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Speed", position?.let { speedText(it.speed, settings?.speedUnit ?: "kmh") } ?: "—", Modifier.weight(1f))
                StatCard("Battery", Attr.double(position?.attributes ?: emptyMap(), "batteryLevel")?.let { "${it.toInt()}%" } ?: "—", Modifier.weight(1f))
                StatCard("Ignition", Attr.bool(position?.attributes ?: emptyMap(), "ignition")?.let { if (it) "On" else "Off" } ?: "—", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                ActionButton(Icons.Default.History, "History") { onHistory(deviceId) }
                ActionButton(Icons.Default.Send, "Command") { onCommands(deviceId) }
                ActionButton(Icons.Default.Share, "Share") { share() }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Status", device.status.replaceFirstChar { it.uppercase() })
                    InfoRow("Last update", formatTime(device.lastUpdate))
                    InfoRow("Fix time", formatTime(position?.fixTime))
                    InfoRow("Address", position?.address ?: "—")
                    InfoRow("Phone", device.phone ?: "—")
                    InfoRow("Model", device.model ?: "—")
                    InfoRow("Protocol", position?.protocol ?: "—")
                }
            }
            Text("Sensors", style = MaterialTheme.typography.titleMedium)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    val sensors = position?.attributes?.filterKeys { it != "driverUniqueId" }.orEmpty()
                    if (sensors.isEmpty()) {
                        Text("No sensor data", color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    if (sharing) {
        Dialog(onDismissRequest = {}) {
            Card { Text("Creating share link…", modifier = Modifier.padding(24.dp)) }
        }
    }

    if (shareLink != null) {
        Dialog(onDismissRequest = { shareLink = null }) {
            Card {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Share vehicle", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(12.dp))
                    Image(
                        bitmap = qrBitmap(shareLink!!).asImageBitmap(),
                        contentDescription = "Share QR code",
                        modifier = Modifier.size(220.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(shareLink!!, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(shareLink!!)) }) {
                            Text("Copy")
                        }
                        Button(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareLink)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share vehicle"))
                        }) { Text("Share") }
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