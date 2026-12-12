package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.ChatMessage
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.formatTime
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import java.time.Instant
import java.time.temporal.ChronoUnit

private data class ChatLine(val id: String, val text: String, val incoming: Boolean, val time: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsState()
    val liveEvents by viewModel.events.collectAsState()
    val scope = rememberCoroutineScope()
    var deviceId by remember { mutableStateOf(0L) }
    var deviceMenu by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var incoming by remember { mutableStateOf<List<GpsEvent>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()

    val deviceList = devices.values.sortedBy { it.name }

    fun load() {
        scope.launch {
            saved = runCatching { viewModel.api.get<List<ChatMessage>>("api/chat") }.getOrDefault(emptyList())
            if (deviceId != 0L) {
                val params = mutableListOf<Pair<String, String?>>(
                    "deviceId" to deviceId.toString(),
                    "from" to Instant.now().minus(7, ChronoUnit.DAYS).toString(),
                    "to" to Instant.now().toString(),
                )
                listOf("commandResult", "textMessage").forEach { params.add("type" to it) }
                incoming = runCatching { viewModel.api.get<List<GpsEvent>>("api/reports/events", params) }
                    .getOrDefault(emptyList())
            }
        }
    }

    LaunchedEffect(deviceId, reload) { load() }

    LaunchedEffect(deviceId) {
        while (true) {
            delay(15000)
            reload++
        }
    }

    val received = (incoming + liveEvents)
        .filter { it.deviceId == deviceId && (it.type == "commandResult" || it.type == "textMessage") }
        .distinctBy { it.id }
        .mapNotNull { event ->
            val text = Attr.string(event.attributes, "result") ?: Attr.string(event.attributes, "message")
            text?.let { ChatLine("event-${event.id}", it, true, event.eventTime) }
        }

    val lines = saved
        .filter { it.deviceId == deviceId }
        .map { ChatLine(it.id.toString(), it.message, it.direction == "incoming", it.timestamp) } +
        received

    val sorted = lines.sortedBy { it.time ?: "" }
    LaunchedEffect(sorted.size) {
        if (sorted.isNotEmpty()) listState.animateScrollToItem(sorted.lastIndex)
    }

    FleetScreen(
        title = stringResource(R.string.more_chat),
        subtitle = stringResource(R.string.more_chat_sub),
        actions = {
            IconButton(onClick = { reload++ }) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            ExposedDropdownMenuBox(
                expanded = deviceMenu,
                onExpandedChange = { deviceMenu = it },
                modifier = Modifier.padding(16.dp),
            ) {
                OutlinedTextField(
                    value = devices[deviceId]?.name ?: stringResource(R.string.select_vehicle),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.vehicle)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(deviceMenu) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = deviceMenu, onDismissRequest = { deviceMenu = false }) {
                    deviceList.forEach { device ->
                        DropdownMenuItem(
                            text = { Text(device.name) },
                            onClick = { deviceId = device.id; deviceMenu = false },
                        )
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(sorted, key = { it.id }) { line ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.incoming) Alignment.CenterStart else Alignment.CenterEnd) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .background(
                                    if (line.incoming) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    MaterialTheme.shapes.medium,
                                )
                                .padding(10.dp),
                        ) {
                            Text(line.text)
                            Text(
                                formatTime(line.time),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    placeholder = { Text(stringResource(R.string.type_message)) },
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = deviceId != 0L && message.isNotBlank(),
                    onClick = {
                        val text = message.trim()
                        scope.launch {
                            runCatching {
                                viewModel.api.post<JsonElement>(
                                    "api/commands/send",
                                    mapOf(
                                        "deviceId" to deviceId,
                                        "type" to "custom",
                                        "attributes" to mapOf("data" to text),
                                    ),
                                )
                                viewModel.api.post<ChatMessage>(
                                    "api/chat",
                                    mapOf(
                                        "deviceId" to deviceId,
                                        "message" to text,
                                        "direction" to "outgoing",
                                        "timestamp" to Instant.now().toString(),
                                    ),
                                )
                            }
                            message = ""
                            reload++
                        }
                    },
                ) {
                    Icon(Icons.Default.Send, contentDescription = stringResource(R.string.send))
                }
            }
        }
    }
}
