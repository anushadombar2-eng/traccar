package com.fleettrack.manager.ui.screens

import com.fleettrack.manager.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.components.VehicleCard

@Composable
fun VehiclesScreen(viewModel: AppViewModel, onVehicleClick: (Long) -> Unit) {
    val devices by viewModel.devices.collectAsState()
    val positions by viewModel.positions.collectAsState()
    val settings by viewModel.settings.collectAsState(initial = null)
    var keyword by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }

    val filtered = devices.values
        .filter { device ->
            val position = positions[device.id]
            val matchesFilter = when (filter) {
                "online" -> device.status == "online"
                "offline" -> device.status != "online"
                "moving" -> device.status == "online" && (position?.speed ?: 0.0) > 1.0
                else -> true
            }
            val matchesKeyword = keyword.isBlank() ||
                device.name.contains(keyword, true) ||
                device.uniqueId.contains(keyword, true)
            matchesFilter && matchesKeyword
        }
        .sortedWith(compareBy({ it.status != "online" }, { it.name.lowercase() }))

    FleetScreen(title = stringResource(R.string.more_vehicles), subtitle = stringResource(R.string.vehicles_selected, devices.size)) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.search_vehicle)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("all" to R.string.all, "online" to R.string.ev_online, "offline" to R.string.state_offline, "moving" to R.string.state_running).forEach { (key, label) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            if (filtered.isEmpty()) {
                EmptyState(stringResource(R.string.no_vehicles), stringResource(R.string.no_vehicles_body))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { device ->
                        VehicleCard(
                            device = device,
                            position = positions[device.id],
                            speedUnit = settings?.speedUnit ?: "kmh",
                            onClick = { onVehicleClick(device.id) },
                        )
                    }
                }
            }
        }
    }
}