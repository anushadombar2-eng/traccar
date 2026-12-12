package com.fleettrack.manager.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.fleettrack.manager.R
import com.fleettrack.manager.core.model.formatEventType

/** String resource for a Traccar event type, or null when it has no translation. */
private fun eventNameRes(type: String): Int? = when (type) {
    "deviceOverspeed", "alertOverspeed" -> R.string.ev_overspeed
    "deviceOnline" -> R.string.ev_online
    "deviceOffline" -> R.string.ev_offline
    "deviceUnknown" -> R.string.ev_unknown
    "deviceMoving" -> R.string.ev_moving
    "deviceStopped" -> R.string.ev_stopped
    "deviceInactive" -> R.string.ev_inactive
    "geofenceEnter" -> R.string.ev_geofence_enter
    "geofenceExit" -> R.string.ev_geofence_exit
    "ignitionOn" -> R.string.ev_ignition_on
    "ignitionOff" -> R.string.ev_ignition_off
    "alarm" -> R.string.ev_alarm
    "commandResult" -> R.string.ev_command_result
    "textMessage" -> R.string.ev_message
    "driverChanged" -> R.string.ev_driver_changed
    "maintenance" -> R.string.ev_maintenance
    "deviceFuelDrop" -> R.string.ev_fuel_drop
    "deviceFuelIncrease" -> R.string.ev_fuel_refill
    "alertStopDuration" -> R.string.ev_long_stop
    "alertIdleDuration" -> R.string.ev_long_idle
    "alertOfflineDuration" -> R.string.ev_long_offline
    "alertStartMoving" -> R.string.ev_start_moving
    "alertMoveDuration" -> R.string.ev_long_drive
    "alertIgnitionDuration" -> R.string.ev_long_ignition
    else -> null
}

/** Event name in the app language. */
@Composable
fun eventName(type: String): String = eventName(LocalContext.current, type)

fun eventName(context: Context, type: String): String =
    eventNameRes(type)?.let { context.getString(it) } ?: formatEventType(type)

/** Task status stored in English on the server, shown in the app language. */
fun taskStatusName(context: Context, status: String): String = when (status) {
    "Pending" -> context.getString(R.string.task_pending)
    "In progress" -> context.getString(R.string.task_in_progress)
    "Completed" -> context.getString(R.string.task_completed)
    "Failed" -> context.getString(R.string.task_failed)
    else -> status
}

/** Expense category stored in English on the server, shown in the app language. */
fun expenseCategoryName(context: Context, category: String): String = when (category) {
    "Fuel" -> context.getString(R.string.fuel)
    "Maintenance" -> context.getString(R.string.more_maintenance)
    "Insurance" -> context.getString(R.string.doc_insurance)
    "Toll" -> context.getString(R.string.exp_toll)
    "Other" -> context.getString(R.string.exp_other)
    else -> category
}
