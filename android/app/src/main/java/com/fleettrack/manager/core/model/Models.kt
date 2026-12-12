package com.fleettrack.manager.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Serializable
data class ServerInfo(
    val id: Long = 0,
    val attributes: Map<String, JsonElement> = emptyMap(),
    val registration: Boolean = false,
    val readonly: Boolean = false,
    val deviceReadonly: Boolean = false,
    val version: String? = null,
    val emailEnabled: Boolean = false,
    val geocoderEnabled: Boolean = false,
    val openIdEnabled: Boolean = false,
)

@Serializable
data class User(
    val id: Long = 0,
    val name: String = "",
    val email: String = "",
    val administrator: Boolean = false,
    val readonly: Boolean = false,
    val deviceReadonly: Boolean = false,
    val userLimit: Int = 0,
    val deviceLimit: Int = -1,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Device(
    val id: Long = 0,
    val name: String = "",
    val uniqueId: String = "",
    val status: String = "unknown",
    val disabled: Boolean = false,
    val lastUpdate: String? = null,
    val groupId: Long = 0,
    val category: String? = null,
    val phone: String? = null,
    val model: String? = null,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Position(
    val id: Long = 0,
    val deviceId: Long = 0,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val speed: Double = 0.0,
    val course: Double = 0.0,
    val altitude: Double = 0.0,
    val address: String? = null,
    val fixTime: String? = null,
    val valid: Boolean = true,
    val protocol: String? = null,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class GpsEvent(
    val id: Long = 0,
    val deviceId: Long = 0,
    val type: String = "",
    val eventTime: String? = null,
    val positionId: Long = 0,
    val geofenceId: Long = 0,
    val maintenanceId: Long = 0,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Group(
    val id: Long = 0,
    val name: String = "",
    val groupId: Long = 0,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Geofence(
    val id: Long = 0,
    val name: String = "",
    val description: String? = null,
    val area: String = "",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Driver(
    val id: Long = 0,
    val name: String = "",
    val uniqueId: String = "",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Maintenance(
    val id: Long = 0,
    val name: String = "",
    val type: String = "",
    val start: Double = 0.0,
    val period: Double = 0.0,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Command(
    val id: Long = 0,
    val description: String = "",
    val type: String = "",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class NotificationRule(
    val id: Long = 0,
    val type: String = "",
    val always: Boolean = false,
    val notificators: String = "",
    val description: String = "",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Task(
    val id: Long = 0,
    val title: String = "",
    val description: String = "",
    val deviceId: Long = 0,
    val dueDate: String? = null,
    val status: String = "Pending",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class Expense(
    val id: Long = 0,
    val name: String = "",
    val category: String = "",
    val amount: Double = 0.0,
    val deviceId: Long = 0,
    val expenseDate: String? = null,
    val notes: String = "",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class ChatMessage(
    val id: Long = 0,
    val deviceId: Long = 0,
    val message: String = "",
    val direction: String = "outgoing",
    val timestamp: String? = null,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class ShareToken(
    val token: String = "",
    val expiration: String? = null,
)

@Serializable
data class CalendarItem(
    val id: Long = 0,
    val name: String = "",
    val data: String = "",
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class ReportSchedule(
    val id: Long = 0,
    val type: String = "",
    val description: String = "",
    val calendarId: Long = 0,
    val attributes: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class SummaryItem(
    val deviceId: Long = 0,
    val deviceName: String = "",
    val distance: Double = 0.0,
    val averageSpeed: Double = 0.0,
    val maxSpeed: Double = 0.0,
    val spentFuel: Double = 0.0,
    val startOdometer: Double = 0.0,
    val endOdometer: Double = 0.0,
    val startTime: String? = null,
    val endTime: String? = null,
    val engineHours: Long = 0,
)

@Serializable
data class TripItem(
    val deviceId: Long = 0,
    val deviceName: String = "",
    val distance: Double = 0.0,
    val averageSpeed: Double = 0.0,
    val maxSpeed: Double = 0.0,
    val startTime: String? = null,
    val endTime: String? = null,
    val startAddress: String? = null,
    val endAddress: String? = null,
    val duration: Long = 0,
    val driverName: String? = null,
)

@Serializable
data class StopItem(
    val deviceId: Long = 0,
    val deviceName: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val address: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val duration: Long = 0,
    val engineHours: Long = 0,
)

@Serializable
data class GeofenceItem(
    val deviceId: Long = 0,
    val deviceName: String = "",
    val geofenceId: Long = 0,
    val startTime: String? = null,
    val endTime: String? = null,
)

object Attr {
    fun primitive(map: Map<String, JsonElement>, key: String): JsonPrimitive? =
        map[key] as? JsonPrimitive

    fun string(map: Map<String, JsonElement>, key: String): String? =
        primitive(map, key)?.content

    fun double(map: Map<String, JsonElement>, key: String): Double? =
        primitive(map, key)?.doubleOrNull

    fun bool(map: Map<String, JsonElement>, key: String): Boolean? =
        primitive(map, key)?.booleanOrNull

    fun int(map: Map<String, JsonElement>, key: String): Int? = double(map, key)?.toInt()
}

fun parseInstant(value: String?): Instant? {
    if (value.isNullOrBlank()) return null
    return runCatching { Instant.parse(value) }
        .recoverCatching { OffsetDateTime.parse(value).toInstant() }
        .getOrNull()
}

fun formatTime(value: String?, pattern: String = "MMM d, HH:mm"): String {
    val instant = parseInstant(value) ?: return "—"
    return DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.systemDefault()).format(instant)
}

fun formatDuration(millis: Long): String {
    val totalMinutes = millis / 60000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

fun speedText(knots: Double, unit: String): String {
    val (value, suffix) = when (unit) {
        "kmh" -> knots * 1.852 to "km/h"
        "mph" -> knots * 1.15078 to "mph"
        else -> knots to "kn"
    }
    return "${String.format("%.0f", value)} $suffix"
}

fun distanceText(meters: Double, unit: String): String = when (unit) {
    "mi" -> String.format("%.1f mi", meters / 1609.344)
    "km" -> String.format("%.1f km", meters / 1000.0)
    else -> String.format("%.1f km", meters / 1000.0)
}

fun formatEventType(type: String): String = when (type) {
    "deviceOverspeed" -> "Overspeed"
    "deviceOnline" -> "Online"
    "deviceOffline" -> "Offline"
    "deviceMoving" -> "Moving"
    "deviceStopped" -> "Stopped"
    "deviceInactive" -> "Inactive"
    "geofenceEnter" -> "Geofence enter"
    "geofenceExit" -> "Geofence exit"
    "geofenceCrossed" -> "Geofence crossing"
    "ignitionOn" -> "Ignition on"
    "ignitionOff" -> "Ignition off"
    "alarm" -> "Alarm"
    "commandResult" -> "Command reply"
    "textMessage" -> "Message"
    "driverChanged" -> "Driver changed"
    "maintenance" -> "Maintenance"
    "deviceFuelDrop" -> "Fuel drop"
    "deviceFuelIncrease" -> "Fuel refill"
    "alertOverspeed" -> "Overspeed"
    "alertStopDuration" -> "Long stop"
    "alertIdleDuration" -> "Long idle"
    else -> type.replace(Regex("([A-Z])"), " $1").replaceFirstChar { it.uppercase() }
}