package com.fleettrack.manager.core.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Simple vehicle states used by the owner-facing dashboard.
 * Speed in Traccar positions is in knots; 1.6 kn is roughly 3 km/h.
 */
enum class VehicleState(val label: String) {
    RUNNING("Running"),
    IDLE("Idle"),
    STOPPED("Stopped"),
    OFFLINE("Offline"),
    NO_DATA("No GPS"),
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

/** Time since the last update, for example "5 min ago". */
fun sinceText(value: String?): String {
    val instant = parseInstant(value) ?: return "Never"
    val duration = Duration.between(instant, Instant.now())
    val minutes = duration.toMinutes()
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} hr ago"
        else -> "${minutes / (24 * 60)} days ago"
    }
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
    while (index < readings.size) {
        val (startPosition, start) = readings[anchor]
        val (_, current) = readings[index]
        val delta = current.value - start.value
        val windowEnd = parseInstant(readings[index].first.fixTime)
        val windowStart = parseInstant(startPosition.fixTime)
        val withinWindow = windowStart == null || windowEnd == null ||
            Duration.between(windowStart, windowEnd).toMinutes() <= 30
        // Refills and theft happen while parked; fuel burned while driving is not an event.
        val parked = (anchor + 1..index).all { readings[it].first.speed < PARKED_SPEED_KNOTS }
        if (kotlin.math.abs(delta) >= threshold && withinWindow && parked) {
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
            if (!withinWindow || readings[index].first.speed >= PARKED_SPEED_KNOTS) anchor = index
            index++
            if (index - anchor > 10) anchor++
        }
    }
    return changes
}
