package com.fleettrack.manager.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.formatEventType

class NotificationHelper(private val context: Context) {
    private val channelId = "fleet_events"

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                localized().getString(com.fleettrack.manager.R.string.channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = localized().getString(com.fleettrack.manager.R.string.channel_description) }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    // Notifications use the in-app language, not only the phone language.
    private fun localized() = com.fleettrack.manager.core.settings.AppLocale.wrap(context)

    fun notify(events: List<GpsEvent>, vehicleName: (Long) -> String? = { null }) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = NotificationManagerCompat.from(context)
        events.take(5).forEach { event ->
            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle(com.fleettrack.manager.ui.components.eventName(localized(), event.type))
                .setContentText(vehicleName(event.deviceId) ?: localized().getString(com.fleettrack.manager.R.string.vehicle_n, event.deviceId.toInt()))
                .setAutoCancel(true)
                .build()
            manager.notify(event.id.toInt(), notification)
        }
    }
}