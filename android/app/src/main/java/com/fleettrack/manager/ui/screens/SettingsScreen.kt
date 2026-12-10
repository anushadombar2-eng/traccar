package com.fleettrack.manager.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.BuildConfig
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.FleetScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var serverDialog by remember { mutableStateOf(false) }
    var serverInput by remember { mutableStateOf(settings?.serverUrl ?: "") }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    FleetScreen(title = "Settings", subtitle = "App and connection preferences") { padding ->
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
                    Text("Server", style = MaterialTheme.typography.titleMedium)
                    Text(
                        settings?.serverUrl ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = {
                            serverInput = settings?.serverUrl ?: ""
                            serverDialog = true
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        Text("Change server")
                    }
                }
            }
            DropdownSetting(
                label = "Theme",
                value = settings?.themeMode ?: "system",
                options = listOf("system" to "System", "light" to "Light", "dark" to "Dark"),
                onSelect = { value -> scope.launch { viewModel.store.updateTheme(value) } },
            )
            DropdownSetting(
                label = "Speed unit",
                value = settings?.speedUnit ?: "kmh",
                options = listOf("kmh" to "km/h", "mph" to "mph", "kn" to "knots"),
                onSelect = { value -> scope.launch { viewModel.store.updateSpeedUnit(value) } },
            )
            DropdownSetting(
                label = "Distance unit",
                value = settings?.distanceUnit ?: "km",
                options = listOf("km" to "Kilometers", "mi" to "Miles", "nmi" to "Nautical miles"),
                onSelect = { value -> scope.launch { viewModel.store.updateDistanceUnit(value) } },
            )
            DropdownSetting(
                label = "Map style",
                value = settings?.mapStyle ?: "liberty",
                options = listOf("liberty" to "Streets", "positron" to "Light", "dark" to "Dark"),
                onSelect = { value -> scope.launch { viewModel.store.updateMapStyle(value) } },
            )
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Enable notifications")
            }
            OutlinedButton(onClick = { viewModel.logout() }, modifier = Modifier.fillMaxWidth()) {
                Text("Sign out")
            }
            Text(
                "FleetTrack ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (serverDialog) {
        AlertDialog(
            onDismissRequest = { serverDialog = false },
            title = { Text("Server URL") },
            text = {
                OutlinedTextField(
                    value = serverInput,
                    onValueChange = { serverInput = it },
                    label = { Text("https://your-server") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            viewModel.store.updateServerUrl(serverInput.trim())
                            viewModel.logout()
                        }
                        serverDialog = false
                    },
                ) { Text("Save and sign out") }
            },
            dismissButton = { TextButton(onClick = { serverDialog = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownSetting(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            OutlinedTextField(
                value = options.firstOrNull { it.first == value }?.second ?: value,
                onValueChange = {},
                readOnly = true,
                label = { Text(label) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (key, title) ->
                    DropdownMenuItem(
                        text = { Text(title) },
                        onClick = { onSelect(key); expanded = false },
                    )
                }
            }
        }
    }
}