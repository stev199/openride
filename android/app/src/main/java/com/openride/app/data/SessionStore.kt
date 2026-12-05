package com.openride.app.data

import android.content.Context
import android.content.SharedPreferences

/** Session persistence: token + cached user + local app settings. */
class SessionStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("openride_session", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString("token", null)
        set(v) = prefs.edit().putString("token", v).apply()

    var userName: String
        get() = prefs.getString("userName", "") ?: ""
        set(v) = prefs.edit().putString("userName", v).apply()

    var isDriver: Boolean
        get() = prefs.getBoolean("isDriver", false)
        set(v) = prefs.edit().putBoolean("isDriver", v).apply()

    var offlineMapsReady: Boolean
        get() = prefs.getBoolean("offlineMapsReady", true) // tiles cached flag
        set(v) = prefs.edit().putBoolean("offlineMapsReady", v).apply()

    var offlineNetwork: Boolean
        get() = prefs.getBoolean("offlineNetwork", false)
        set(v) = prefs.edit().putBoolean("offlineNetwork", v).apply()

    var relayForOthers: Boolean
        get() = prefs.getBoolean("relayForOthers", false)
        set(v) = prefs.edit().putBoolean("relayForOthers", v).apply()

    var wifiOnlyDownloads: Boolean
        get() = prefs.getBoolean("wifiOnlyDownloads", true)
        set(v) = prefs.edit().putBoolean("wifiOnlyDownloads", v).apply()

    var saveVisitedPlaces: Boolean
        get() = prefs.getBoolean("saveVisitedPlaces", true)
        set(v) = prefs.edit().putBoolean("saveVisitedPlaces", v).apply()

    fun clear() {
        prefs.edit().clear().apply()
    }
}
