package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.R
import androidx.compose.ui.res.stringResource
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

    FleetScreen(title = stringResource(R.string.more_server), subtitle = stringResource(R.string.more_server_sub)) { padding ->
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
                    InfoRow(stringResource(R.string.srv_version), server?.version ?: "—")
                    InfoRow(stringResource(R.string.srv_registration), if (server?.registration == true) stringResource(R.string.enabled) else stringResource(R.string.disabled))
                    InfoRow(stringResource(R.string.email), if (server?.emailEnabled == true) stringResource(R.string.configured) else stringResource(R.string.not_configured))
                    InfoRow(stringResource(R.string.srv_geocoder), if (server?.geocoderEnabled == true) stringResource(R.string.enabled) else stringResource(R.string.disabled))
                    InfoRow(stringResource(R.string.srv_readonly), if (server?.readonly == true) stringResource(R.string.yes) else stringResource(R.string.no))
                    InfoRow(stringResource(R.string.srv_device_readonly), if (server?.deviceReadonly == true) stringResource(R.string.yes) else stringResource(R.string.no))
                }
            }
            Text(stringResource(R.string.srv_access), style = MaterialTheme.typography.titleMedium)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    ToggleRow(
                        stringResource(R.string.srv_allow_registration),
                        (raw["registration"] as? JsonPrimitive)?.booleanOrNull == true,
                    ) { value -> raw = raw + ("registration" to JsonPrimitive(value)) }
                    ToggleRow(stringResource(R.string.srv_readonly), (raw["readonly"] as? JsonPrimitive)?.booleanOrNull == true) {
                        raw = raw + ("readonly" to JsonPrimitive(it))
                    }
                    ToggleRow(stringResource(R.string.srv_device_readonly), (raw["deviceReadonly"] as? JsonPrimitive)?.booleanOrNull == true) {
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
                        Text(if (saved) stringResource(R.string.saved) else stringResource(R.string.srv_save_access))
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
                Text(stringResource(R.string.srv_open_web))
            }
            val attributes = server?.attributes.orEmpty()
            if (attributes.isNotEmpty()) {
                Text(stringResource(R.string.srv_attributes), style = MaterialTheme.typography.titleMedium)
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