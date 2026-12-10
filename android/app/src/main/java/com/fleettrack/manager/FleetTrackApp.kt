package com.fleettrack.manager

import android.app.Application
import com.fleettrack.manager.core.AppContainer

class FleetTrackApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        org.maplibre.android.MapLibre.getInstance(this)
    }
}

fun android.content.Context.appContainer(): AppContainer =
    (applicationContext as FleetTrackApp).container