package com.fleettrack.manager.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.parseInstant
import java.time.Duration
import java.time.Instant
import com.fleettrack.manager.core.model.Attr
import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.core.model.Driver
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.VehicleState
import com.fleettrack.manager.ui.theme.FleetAmber
import com.fleettrack.manager.ui.theme.FleetBlue
import com.fleettrack.manager.ui.theme.FleetGray
import com.fleettrack.manager.ui.theme.FleetGreen
import com.fleettrack.manager.ui.theme.FleetRed

fun stateColor(state: VehicleState?): Color = when (state) {
    VehicleState.RUNNING -> FleetGreen
    VehicleState.IDLE -> FleetAmber
    VehicleState.STOPPED -> FleetRed
    VehicleState.OFFLINE -> FleetGray
    VehicleState.NO_DATA -> Color(0xFF64748B)
    null -> FleetBlue
}

@Composable
fun StateBadge(state: VehicleState) {
    val color = stateColor(state)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        StatusDot(color, 8)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(state.labelRes), color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

/** Count tile on the dashboard; tapping it filters the vehicle list. */
@Composable
fun StateTile(
    label: String,
    count: Int,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) color.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.medium,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 2.dp),
    ) {
        Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
        FitText(label, MaterialTheme.typography.labelSmall, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Round, tinted icon with a label underneath. */
@Composable
fun QuickAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.12f)),
        ) {
            Icon(icon, contentDescription = label, tint = color)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center)
    }
}

/** Small labelled value, used in rows of stats. */
@Composable
fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Line chart with an optional set of highlighted points (for example fuel drops). */
@Composable
fun LineChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    markers: List<Pair<Int, Color>> = emptyList(),
) {
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    Canvas(modifier.fillMaxWidth().height(160.dp)) {
        if (values.size < 2) return@Canvas
        val min = values.min()
        val max = values.max()
        val range = (max - min).takeIf { it > 0f } ?: 1f
        val stepX = size.width / (values.size - 1)
        fun point(index: Int) = Offset(
            x = index * stepX,
            y = size.height - (values[index] - min) / range * size.height * 0.9f - size.height * 0.05f,
        )
        for (line in 0..3) {
            val y = size.height * line / 3f
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        val path = Path().apply {
            moveTo(point(0).x, point(0).y)
            for (i in 1 until values.size) lineTo(point(i).x, point(i).y)
        }
        drawPath(path, color, style = Stroke(width = 4f))
        markers.forEach { (index, markerColor) ->
            if (index in values.indices) drawCircle(markerColor, radius = 9f, center = point(index))
        }
    }
}

/** Phone number of the driver assigned to the vehicle, if one is known. */
fun driverPhone(device: Device, position: Position?, drivers: Map<String, Driver>): String? {
    val driverId = position?.attributes?.let { Attr.string(it, "driverUniqueId") }
    val fromDriver = driverId?.let { drivers[it] }?.let { Attr.string(it.attributes, "phone") }
    return (fromDriver ?: Attr.string(device.attributes, "driverPhone"))?.takeIf { it.isNotBlank() }
}

fun driverName(position: Position?, drivers: Map<String, Driver>): String? {
    val driverId = position?.attributes?.let { Attr.string(it, "driverUniqueId") } ?: return null
    return drivers[driverId]?.name ?: driverId
}

fun dial(context: Context, phone: String) {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")))
}

/** Opens a maps app with directions to the vehicle. */
fun navigateTo(context: Context, latitude: Double, longitude: Double, label: String) {
    val uri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(label)})")
    val intent = Intent(Intent.ACTION_VIEW, uri)
    runCatching { context.startActivity(intent) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        trailing()
    }
}

/** Time since the last update, for example "5 min ago". */
@Composable
fun sinceText(value: String?): String {
    val instant = parseInstant(value) ?: return stringResource(R.string.since_never)
    val minutes = Duration.between(instant, Instant.now()).toMinutes()
    return when {
        minutes < 1 -> stringResource(R.string.since_just_now)
        minutes < 60 -> stringResource(R.string.since_minutes, minutes.toInt())
        minutes < 24 * 60 -> stringResource(R.string.since_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.since_days, (minutes / (24 * 60)).toInt())
    }
}

/**
 * Single-line centred text that shrinks (down to [minScale]) instead of wrapping,
 * so long words in some languages don't break in the middle. The size is picked
 * by measuring before drawing, so there is no flicker.
 */
@Composable
fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, minScale: Float = 0.7f) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val maxWidth = constraints.maxWidth
        val fitted = remember(text, style, maxWidth) {
            if (!constraints.hasBoundedWidth || !style.fontSize.isSp) return@remember style
            var scale = 1f
            while (scale > minScale) {
                val width = measurer.measure(
                    text,
                    style.copy(fontSize = style.fontSize * scale),
                    maxLines = 1,
                    softWrap = false,
                ).size.width
                if (width <= maxWidth) break
                scale = (scale - 0.05f).coerceAtLeast(minScale)
            }
            style.copy(fontSize = style.fontSize * scale)
        }
        Text(text, style = fitted, color = color, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
}
