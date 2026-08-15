package com.losmi.findmybus

import android.app.Application
import com.losmi.findmybus.cloud.AppCloudServices
import org.maplibre.android.MapLibre
import org.maplibre.android.WellKnownTileServer

class BusLoggerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCloudServices.initialize(this)
        MapLibre.getInstance(this, "", WellKnownTileServer.MapLibre)
    }
}
