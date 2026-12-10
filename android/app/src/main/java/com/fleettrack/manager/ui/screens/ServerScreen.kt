package com.fleettrack.manager.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.InfoRow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

@Composable
fun ServerScreen(viewModel: AppViewModel) {
    val server by viewModel.server.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var raw by remember { mutableStateOf<Map<String, JsonElement>>(emptyMap()) }
    var saved by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        raw = runCatching { viewModel.api.get<Map<String, JsonElement>>("api/server") }.getOrDefault(emptyMap())
    }

    FleetScreen(title = "Server", subtitle = "Traccar configuration") { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Version", server?.version ?: "—")
                    InfoRow("Registration", if (server?.registration == true) "Enabled" else "Disabled")
                    InfoRow("Email", if (server?.emailEnabled == true) "Configured" else "Not configured")
                    InfoRow("Geocoder", if (server?.geocoderEnabled == true) "Enabled" else "Disabled")
                    InfoRow("Read only", if (server?.readonly == true) "Yes" else "No")
                    InfoRow("Device read only", if (server?.deviceReadonly == true) "Yes" else "No")
                }
            }
            Text("Access", style = MaterialTheme.typography.titleMedium)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    ToggleRow(
                        "Allow user registration",
                        (raw["registration"] as? JsonPrimitive)?.booleanOrNull == true,
                    ) { value -> raw = raw + ("registration" to JsonPrimitive(value)) }
                    ToggleRow("Read-only mode", (raw["readonly"] as? JsonPrimitive)?.booleanOrNull == true) {
                        raw = raw + ("readonly" to JsonPrimitive(it))
                    }
                    ToggleRow("Device read-only", (raw["deviceReadonly"] as? JsonPrimitive)?.booleanOrNull == true) {
                        raw = raw + ("deviceReadonly" to JsonPrimitive(it))
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                runCatching { viewModel.api.put<com.fleettrack.manager.core.model.ServerInfo>("api/server", raw) }
                                saved = true
                                viewModel.refresh()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (saved) "Saved" else "Save access settings")
                    }
                }
            }
            Button(
                onClick = {
                    val url = settings?.serverUrl ?: return@Button
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open web console")
            }
            val attributes = server?.attributes.orEmpty()
            if (attributes.isNotEmpty()) {
                Text("Server attributes", style = MaterialTheme.typography.titleMedium)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(16.dp)) {
                        attributes.forEach { (key, value) ->
                            InfoRow(key, value.toString().trim('"'))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}