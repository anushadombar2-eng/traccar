package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.core.model.Command
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

private val quickCommands = listOf(
    "positionSingle" to R.string.cmd_position,
    "positionPeriodic" to R.string.cmd_periodic,
    "positionStop" to R.string.cmd_stop_periodic,
    "engineStop" to R.string.stop_engine,
    "engineResume" to R.string.start_engine,
    "alarmArm" to R.string.cmd_arm,
    "alarmDisarm" to R.string.cmd_disarm,
)

@Composable
fun CommandsScreen(viewModel: AppViewModel, deviceId: Long, onBack: () -> Unit) {
    val devices by viewModel.devices.collectAsState()
    val device = devices[deviceId]
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var saved by remember { mutableStateOf<List<Command>>(emptyList()) }
    var result by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        saved = runCatching { viewModel.api.get<List<Command>>("api/commands") }.getOrDefault(emptyList())
    }

    fun send(type: String, attributes: Map<String, String> = emptyMap()) {
        scope.launch {
            result = runCatching {
                viewModel.api.post<JsonElement>(
                    "api/commands/send",
                    mapOf(
                        "deviceId" to deviceId,
                        "type" to type,
                        "attributes" to attributes,
                    ),
                )
                context.getString(R.string.command_sent)
            }.getOrElse { context.getString(R.string.command_failed, it.message ?: "") }
        }
    }

    FleetScreen(
        title = stringResource(R.string.command),
        subtitle = device?.name,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { items(quickCommands) { (type, label) ->
                CommandCard(stringResource(label), type) { send(type) }
            }
            if (saved.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.saved_commands),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(saved, key = { it.id }) { command ->
                    CommandCard(command.description.ifBlank { command.type }, command.type) {
                        val attributes = command.attributes.mapValues { it.value.toString().trim('"') }
                        send(command.type, attributes)
                    }
                }
            }
            if (result != null) {
                item { Text(result!!, color = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

@Composable
private fun CommandCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}