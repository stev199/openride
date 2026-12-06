package com.openride.app

import android.app.Application
import android.util.Log
import org.osmdroid.config.Configuration

class OpenRideApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Log.d("OpenRide", "Application.onCreate")
        // osmdroid: cache tiles locally (offline maps feature)
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = getDir("osmdroid", MODE_PRIVATE)
            osmdroidTileCache = getDir("osmdroid_tiles", MODE_PRIVATE)
        }
        Log.d("OpenRide", "Application.onCreate done")
    }
}
