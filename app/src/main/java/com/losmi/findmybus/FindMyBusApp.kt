package com.losmi.findmybus

import android.app.Application
import org.maplibre.android.MapLibre
import org.maplibre.android.WellKnownTileServer
import com.losmi.findmybus.cloud.AppCloudServices

class FindMyBusApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCloudServices.initialize(this)
        MapLibre.getInstance(this, "", WellKnownTileServer.MapLibre)
    }
}
