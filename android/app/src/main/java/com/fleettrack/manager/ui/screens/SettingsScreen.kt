package com.fleettrack.manager.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.fleettrack.manager.BuildConfig
import com.fleettrack.manager.R
import com.fleettrack.manager.core.settings.AppLocale
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.theme.FleetRed
import kotlinx.coroutines.launch

private data class Choice(val key: String, val label: String)

@Composable
fun SettingsScreen(viewModel: AppViewModel, onAlertSettings: () -> Unit) {
    val settings by viewModel.settings.collectAsState(initial = null)
    val user by viewModel.user.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<String?>(null) }
    var serverInput by remember { mutableStateOf("") }
    var confirmLogout by remember { mutableStateOf(false) }

    fun notificationsAllowed() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var notificationsOn by remember { mutableStateOf(notificationsAllowed()) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = it
    }

    val languageKey = AppLocale.get(context)
    val languages = AppLocale.supported.map { (key, label) -> Choice(key, if (key.isBlank()) stringResource(R.string.language_system) else label) }
    val themes = listOf(
        Choice("system", stringResource(R.string.theme_system)),
        Choice("light", stringResource(R.string.map_light)),
        Choice("dark", stringResource(R.string.map_dark)),
    )
    val maps = listOf(
        Choice("liberty", stringResource(R.string.map_streets)),
        Choice("positron", stringResource(R.string.map_light)),
        Choice("dark", stringResource(R.string.map_dark)),
    )
    val speeds = listOf(Choice("kmh", "km/h"), Choice("mph", "mph"), Choice("kn", stringResource(R.string.unit_knots)))
    val distances = listOf(
        Choice("km", stringResource(R.string.unit_kilometres)),
        Choice("mi", stringResource(R.string.unit_miles)),
        Choice("nmi", stringResource(R.string.unit_nautical_miles)),
    )
    fun label(list: List<Choice>, key: String?) = list.firstOrNull { it.key == key }?.label ?: list.first().label

    FleetScreen(title = stringResource(R.string.more_settings), subtitle = stringResource(R.string.settings_subtitle)) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).background(Color.White.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(user?.name?.ifBlank { null } ?: user?.email ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Text(user?.email ?: "", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                        if (user?.administrator == true) {
                            Text(stringResource(R.string.administrator), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            SettingsGroup(R.string.settings_display) {
                SettingsRow(Icons.Default.Language, stringResource(R.string.language), label(languages, languageKey)) { dialog = "language" }
                SettingsRow(Icons.Default.DarkMode, stringResource(R.string.theme), label(themes, settings?.themeMode)) { dialog = "theme" }
                SettingsRow(Icons.Default.Map, stringResource(R.string.map_style), label(maps, settings?.mapStyle)) { dialog = "map" }
            }
            SettingsGroup(R.string.settings_units) {
                SettingsRow(Icons.Default.Speed, stringResource(R.string.speed_unit), label(speeds, settings?.speedUnit)) { dialog = "speed" }
                SettingsRow(Icons.Default.Straighten, stringResource(R.string.distance_unit), label(distances, settings?.distanceUnit)) { dialog = "distance" }
            }
            SettingsGroup(R.string.settings_notifications) {
                SettingsRow(
                    Icons.Default.Notifications,
                    stringResource(R.string.phone_notifications),
                    stringResource(if (notificationsOn) R.string.on else R.string.off),
                ) {
                    if (!notificationsOn && Build.VERSION.SDK_INT >= 33) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                SettingsRow(Icons.Default.NotificationsActive, stringResource(R.string.alert_settings), stringResource(R.string.alert_settings_row), onClick = onAlertSettings)
            }
            SettingsGroup(R.string.settings_account) {
                SettingsRow(Icons.Default.Dns, stringResource(R.string.server_address), settings?.serverUrl ?: "") {
                    serverInput = settings?.serverUrl ?: ""
                    dialog = "server"
                }
                SettingsRow(Icons.AutoMirrored.Filled.Logout, stringResource(R.string.sign_out), null, tint = FleetRed) { confirmLogout = true }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val choiceDialog: Triple<Int, List<Choice>, String?>? = when (dialog) {
        "language" -> Triple(R.string.language, languages, languageKey)
        "theme" -> Triple(R.string.theme, themes, settings?.themeMode ?: "system")
        "map" -> Triple(R.string.map_style, maps, settings?.mapStyle ?: "liberty")
        "speed" -> Triple(R.string.speed_unit, speeds, settings?.speedUnit ?: "kmh")
        "distance" -> Triple(R.string.distance_unit, distances, settings?.distanceUnit ?: "km")
        else -> null
    }
    choiceDialog?.let { (title, options, selected) ->
        val kind = dialog
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(title)) },
            text = {
                Column {
                    options.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                dialog = null
                                when (kind) {
                                    "language" -> if (option.key != languageKey) {
                                        AppLocale.set(context, option.key)
                                        (context as? Activity)?.recreate()
                                    }
                                    "theme" -> scope.launch { viewModel.store.updateTheme(option.key) }
                                    "map" -> scope.launch { viewModel.store.updateMapStyle(option.key) }
                                    "speed" -> scope.launch { viewModel.store.updateSpeedUnit(option.key) }
                                    "distance" -> scope.launch { viewModel.store.updateDistanceUnit(option.key) }
                                }
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option.key == selected, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(option.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    if (dialog == "server") {
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.server_address)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = serverInput,
                        onValueChange = { serverInput = it },
                        placeholder = { Text("http://54.169.50.254") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.server_change_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = serverInput.isNotBlank(), onClick = {
                    dialog = null
                    scope.launch {
                        viewModel.store.updateServerUrl(serverInput.trim())
                        viewModel.logout()
                    }
                }) { Text(stringResource(R.string.save_and_sign_out)) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(stringResource(R.string.sign_out_q)) },
            confirmButton = {
                TextButton(onClick = { confirmLogout = false; viewModel.logout() }) {
                    Text(stringResource(R.string.sign_out), color = FleetRed)
                }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SettingsGroup(@StringRes title: Int, content: @Composable () -> Unit) {
    Column {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    value: String?,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, color = if (tint == FleetRed) FleetRed else MaterialTheme.colorScheme.onSurface)
            if (!value.isNullOrBlank()) {
                Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForwardIos,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
    }
    HorizontalDivider(Modifier.padding(start = 54.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}
