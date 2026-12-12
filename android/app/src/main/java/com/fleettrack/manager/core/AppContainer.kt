package com.fleettrack.manager.core

import android.content.Context
import com.fleettrack.manager.core.data.FleetRepository
import com.fleettrack.manager.core.network.FleetApi
import com.fleettrack.manager.core.network.SessionCookieJar
import com.fleettrack.manager.core.notifications.NotificationHelper
import com.fleettrack.manager.core.realtime.LiveSocket
import com.fleettrack.manager.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsStore(context)
    val cookieJar = SessionCookieJar(context)
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    val api = FleetApi(httpClient, settings, cookieJar)
    val liveSocket = LiveSocket(httpClient, api)
    private val notificationHelper = NotificationHelper(context)
    val repository: FleetRepository = FleetRepository(api, liveSocket) { events ->
        notificationHelper.notify(events) { id -> repository.devices.value[id]?.name }
    }
}