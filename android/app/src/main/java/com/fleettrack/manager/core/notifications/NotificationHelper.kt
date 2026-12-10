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
                "Fleet events",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Device events and alerts" }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    fun notify(events: List<GpsEvent>) {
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
                .setContentTitle(formatEventType(event.type))
                .setContentText("Device ${event.deviceId}")
                .setAutoCancel(true)
                .build()
            manager.notify(event.id.toInt(), notification)
        }
    }
}