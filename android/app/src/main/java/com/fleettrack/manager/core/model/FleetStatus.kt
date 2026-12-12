package com.fleettrack.manager.core.model

import androidx.annotation.StringRes
import com.fleettrack.manager.R
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Simple vehicle states used by the owner-facing dashboard.
 * Speed in Traccar positions is in knots; 1.6 kn is roughly 3 km/h.
 */
enum class VehicleState(@StringRes val labelRes: Int) {
    RUNNING(R.string.state_running),
    IDLE(R.string.state_idle),
    STOPPED(R.string.state_stopped),
    OFFLINE(R.string.state_offline),
    NO_DATA(R.string.state_no_gps),
}

private const val MOVING_SPEED_KNOTS = 1.6
private const val PARKED_SPEED_KNOTS = 3.0

fun vehicleState(device: Device, position: Position?): VehicleState {
    if (position == null) return VehicleState.NO_DATA
    if (device.status != "online") return VehicleState.OFFLINE
    val attributes = position.attributes
    val moving = position.speed > MOVING_SPEED_KNOTS || Attr.bool(attributes, "motion") == true && position.speed > 0.5
    if (moving) return VehicleState.RUNNING
    return if (Attr.bool(attributes, "ignition") == true) VehicleState.IDLE else VehicleState.STOPPED
}

/** Start of the current day in the phone's time zone, and now. */
fun todayRange(): Pair<Instant, Instant> {
    val zone = ZoneId.systemDefault()
    return LocalDate.now(zone).atStartOfDay(zone).toInstant() to Instant.now()
}

fun dayRange(daysAgo: Long): Pair<Instant, Instant> {
    val zone = ZoneId.systemDefault()
    val day = LocalDate.now(zone).minusDays(daysAgo)
    val start = day.atStartOfDay(zone).toInstant()
    val end = if (daysAgo == 0L) Instant.now() else day.plusDays(1).atStartOfDay(zone).toInstant()
    return start to end
}

/** Fuel reading from a position: liters ("fuel") or percent ("fuelLevel"). */
data class FuelReading(val value: Double, val unit: String)

fun fuelReading(position: Position?): FuelReading? {
    val attributes = position?.attributes ?: return null
    Attr.double(attributes, "fuel")?.let { return FuelReading(it, "L") }
    Attr.double(attributes, "fuelLevel")?.let { return FuelReading(it, "%") }
    return null
}

fun fuelText(reading: FuelReading?): String =
    reading?.let { String.format("%.1f %s", it.value, it.unit) } ?: "—"

/** A sudden rise (refill) or fall (possible theft) in fuel between two readings. */
data class FuelChange(
    val time: String?,
    val before: Double,
    val after: Double,
    val unit: String,
    val latitude: Double,
    val longitude: Double,
    val address: String?,
) {
    val amount: Double get() = after - before
    val isRefill: Boolean get() = amount > 0
}

/**
 * Finds refills and drops in a route. Readings are compared over a short
 * window so that sensor noise does not show up as an event.
 * [threshold] is in the reading's unit (liters or percent).
 */
fun detectFuelChanges(route: List<Position>, threshold: Double): List<FuelChange> {
    val readings = route.mapNotNull { position -> fuelReading(position)?.let { position to it } }
    if (readings.size < 2) return emptyList()
    val changes = mutableListOf<FuelChange>()
    var anchor = 0
    var index = 1
    fun minutesBetween(a: Int, b: Int): Long {
        val start = parseInstant(readings[a].first.fixTime) ?: return 0
        val end = parseInstant(readings[b].first.fixTime) ?: return 0
        return Duration.between(start, end).toMinutes()
    }
    while (index < readings.size) {
        // Compare against the oldest reading from the last 30 minutes.
        while (anchor < index - 1 && minutesBetween(anchor, index) > 30) anchor++
        if (readings[index].first.speed >= PARKED_SPEED_KNOTS) {
            // Driving: fuel burned on the road is not an event. Restart from here.
            anchor = index
            index++
            continue
        }
        val start = readings[anchor].second
        val delta = readings[index].second.value - start.value
        if (kotlin.math.abs(delta) >= threshold && minutesBetween(anchor, index) <= 30) {
            // Extend while the trend continues, so one refill is one event.
            var end = index
            while (end + 1 < readings.size) {
                val next = readings[end + 1].second.value - readings[end].second.value
                if (next != 0.0 && (next > 0) == (delta > 0)) end++ else break
            }
            val (endPosition, endReading) = readings[end]
            changes += FuelChange(
                time = endPosition.fixTime,
                before = start.value,
                after = endReading.value,
                unit = start.unit,
                latitude = endPosition.latitude,
                longitude = endPosition.longitude,
                address = endPosition.address,
            )
            anchor = end
            index = end + 1
        } else {
            index++
        }
    }
    return changes
}
