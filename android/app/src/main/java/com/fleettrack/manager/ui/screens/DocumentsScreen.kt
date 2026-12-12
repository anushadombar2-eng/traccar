package com.fleettrack.manager.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.ui.AppViewModel
import com.fleettrack.manager.ui.components.EmptyState
import com.fleettrack.manager.ui.components.FleetScreen
import com.fleettrack.manager.ui.theme.FleetAmber
import com.fleettrack.manager.ui.theme.FleetGray
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Days before expiry when a document counts as "expiring soon". */
const val DOCUMENT_WARNING_DAYS = 30

/**
 * Vehicle documents are stored as device attributes, for example
 * `docInsuranceExpiry = 2027-03-31` and `docInsuranceNumber = ABC123`.
 */
enum class VehicleDocument(val key: String, @StringRes val label: Int) {
    INSURANCE("Insurance", R.string.doc_insurance),
    PUC("Puc", R.string.doc_puc),
    FITNESS("Fitness", R.string.doc_fitness),
    PERMIT("Permit", R.string.doc_permit),
    ROAD_TAX("RoadTax", R.string.doc_road_tax),
    RC("Rc", R.string.doc_rc),
    ;

    val expiryAttribute get() = "doc${key}Expiry"
    val numberAttribute get() = "doc${key}Number"
}

enum class DocumentStatus(@StringRes val label: Int, val color: Color) {
    EXPIRED(R.string.doc_expired, FleetRed),
    SOON(R.string.doc_expiring, FleetAmber),
    VALID(R.string.doc_valid, FleetGreen),
    MISSING(R.string.doc_missing, FleetGray),
}

fun documentExpiry(device: Device, document: VehicleDocument): LocalDate? =
    Attr.string(device.attributes, document.expiryAttribute)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

fun documentStatus(expiry: LocalDate?, today: LocalDate = LocalDate.now()): DocumentStatus = when {
    expiry == null -> DocumentStatus.MISSING
    expiry.isBefore(today) -> DocumentStatus.EXPIRED
    !expiry.isAfter(today.plusDays(DOCUMENT_WARNING_DAYS.toLong())) -> DocumentStatus.SOON
    else -> DocumentStatus.VALID
}

/** Expired and soon-to-expire documents across the fleet, soonest first. */
fun documentAlerts(devices: Collection<Device>): List<Triple<Device, VehicleDocument, LocalDate>> =
    devices.flatMap { device ->
        VehicleDocument.entries.mapNotNull { document ->
            val expiry = documentExpiry(device, document) ?: return@mapNotNull null
            val status = documentStatus(expiry)
            if (status == DocumentStatus.EXPIRED || status == DocumentStatus.SOON) Triple(device, document, expiry) else null
        }
    }.sortedBy { it.third }

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(viewModel: AppViewModel) {
    val devices by viewModel.devices.collectAsState()
    val user by viewModel.user.collectAsState()
    val canEdit = user?.readonly == false && user?.deviceReadonly == false
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf("attention") }
    var editing by remember { mutableStateOf<Pair<Device, VehicleDocument>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()

    val alerts = documentAlerts(devices.values)
    val expiredCount = alerts.count { documentStatus(it.third, today) == DocumentStatus.EXPIRED }
    val soonCount = alerts.size - expiredCount
    val list = devices.values
        .filter { device ->
            filter == "all" || VehicleDocument.entries.any { documentStatus(documentExpiry(device, it), today) in setOf(DocumentStatus.EXPIRED, DocumentStatus.SOON) }
        }
        .sortedBy { device ->
            VehicleDocument.entries.mapNotNull { documentExpiry(device, it) }.minOrNull() ?: LocalDate.MAX
        }

    FleetScreen(title = stringResource(R.string.documents), subtitle = stringResource(R.string.documents_subtitle)) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CountCard(stringResource(R.string.doc_expired), expiredCount, FleetRed, Modifier.weight(1f))
                    CountCard(stringResource(R.string.doc_expiring_30), soonCount, FleetAmber, Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filter == "attention", onClick = { filter = "attention" }, label = { Text(stringResource(R.string.doc_needs_attention)) })
                    FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text(stringResource(R.string.doc_all_vehicles)) })
                }
            }
            if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error) }
            if (list.isEmpty()) {
                item {
                    EmptyState(
                        stringResource(if (filter == "all") R.string.no_vehicles else R.string.doc_all_good),
                        stringResource(if (filter == "all") R.string.no_vehicles_body else R.string.doc_all_good_body),
                        Icons.Default.Description,
                    )
                }
            }
            items(list, key = { it.id }) { device ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(device.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                        VehicleDocument.entries.forEachIndexed { index, document ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            val expiry = documentExpiry(device, document)
                            val status = documentStatus(expiry, today)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = canEdit) { editing = device to document }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(document.label), style = MaterialTheme.typography.bodyMedium)
                                    val number = Attr.string(device.attributes, document.numberAttribute)
                                    val detail = when {
                                        expiry == null -> stringResource(R.string.doc_tap_to_add)
                                        status == DocumentStatus.EXPIRED -> stringResource(R.string.doc_expired_on, expiry.format(dateFormat))
                                        else -> stringResource(R.string.doc_valid_till, expiry.format(dateFormat), ChronoUnit.DAYS.between(today, expiry).toInt())
                                    }
                                    Text(
                                        listOfNotNull(number?.takeIf { it.isNotBlank() }, detail).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Box(
                                    Modifier.background(status.color.copy(alpha = 0.14f), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
                                ) {
                                    Text(stringResource(status.label), color = status.color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { (device, document) ->
        DocumentDialog(
            device = device,
            document = document,
            onDismiss = { editing = null },
            onSave = { number, expiry ->
                editing = null
                error = null
                scope.launch {
                    runCatching {
                        // Read and write the full device so fields this app doesn't model are kept.
                        val current = viewModel.api.get<JsonObject>("api/devices/${device.id}")
                        val attributes = current["attributes"]?.jsonObject.orEmpty().toMutableMap()
                        if (number.isBlank()) attributes.remove(document.numberAttribute) else attributes[document.numberAttribute] = JsonPrimitive(number.trim())
                        if (expiry == null) attributes.remove(document.expiryAttribute) else attributes[document.expiryAttribute] = JsonPrimitive(expiry.toString())
                        viewModel.api.put<JsonObject>("api/devices/${device.id}", JsonObject(current + ("attributes" to JsonObject(attributes))))
                    }.onFailure { error = it.message }
                    viewModel.refresh()
                }
            },
        )
    }
}

@Composable
private fun CountCard(label: String, count: Int, color: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f))) {
        Column(Modifier.padding(14.dp)) {
            Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DocumentDialog(
    device: Device,
    document: VehicleDocument,
    onDismiss: () -> Unit,
    onSave: (String, LocalDate?) -> Unit,
) {
    var number by remember { mutableStateOf(Attr.string(device.attributes, document.numberAttribute) ?: "") }
    var expiry by remember { mutableStateOf(documentExpiry(device, document)) }
    var picking by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${stringResource(document.label)} · ${device.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it.take(40) },
                    label = { Text(stringResource(R.string.doc_number)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(expiry?.format(dateFormat) ?: stringResource(R.string.doc_pick_expiry))
                }
                if (expiry != null) {
                    TextButton(onClick = { expiry = null }) { Text(stringResource(R.string.doc_clear_date)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(number, expiry) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (expiry ?: LocalDate.now().plusYears(1)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { expiry = LocalDate.ofEpochDay(it / 86_400_000L) }
                    picking = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } },
        ) {
            DatePicker(state = state)
        }
    }
}
