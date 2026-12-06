package com.openride.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openride.app.data.Api
import com.openride.app.data.Driver
import com.openride.app.data.Place
import com.openride.app.data.Ride
import com.openride.app.data.RideOption
import com.openride.app.data.SessionStore
import com.openride.app.data.User
import com.openride.app.data.WalletTx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single shared ViewModel for the whole app (small app, keeps state simple).
 * All API calls run on IO dispatcher; state exposed via Compose observables.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SessionStore(app)

    init {
        // Release builds bootstrap from an unreachable placeholder base and let
        // Api discover the live demo tunnel URL. Debug builds (CI emulator, local
        // dev) keep the configured base — discovery must never redirect them.
        Api.allowDiscovery = !BuildConfig.DEBUG
    }

    var token by mutableStateOf<String?>(null)
        private set
    var user by mutableStateOf<User?>(null)
        private set
    var places by mutableStateOf<List<Place>>(emptyList())
        private set
    var nearbyDrivers by mutableStateOf<List<Driver>>(emptyList())
        private set
    var activeRide by mutableStateOf<Ride?>(null)
        private set
    var rideHistory by mutableStateOf<List<Ride>>(emptyList())
        private set
    var walletPoints by mutableStateOf(0)
        private set
    var walletUsd by mutableStateOf(0.0)
        private set
    var walletTx by mutableStateOf<List<WalletTx>>(emptyList())
        private set
    var estimateOptions by mutableStateOf<List<RideOption>>(emptyList())
        private set
    var driverOnline by mutableStateOf(false)
        private set
    var isDriverMode by mutableStateOf(false)
        private set

    // Offline/local feature flags (persisted)
    var offlineMapsReady by mutableStateOf(store.offlineMapsReady)
    var offlineNetwork by mutableStateOf(store.offlineNetwork)
    var relayForOthers by mutableStateOf(store.relayForOthers)
    var wifiOnlyDownloads by mutableStateOf(store.wifiOnlyDownloads)
    var saveVisitedPlaces by mutableStateOf(store.saveVisitedPlaces)

    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<String?>(null)
        private set

    private var pollJob: Job? = null

    init {
        val tok = store.token
        if (tok != null) {
            Api.configure(BuildConfig.API_BASE, tok)
            token = tok
            // restore driver mode flag from the persisted session immediately
            isDriverMode = store.isDriver
            viewModelScope.launch {
                // re-fetch the profile first: refreshAll() does not load /me,
                // without this the greeting shows "Good evening, " with no name
                // after an app restart with a saved session
                try {
                    val me = withContext(Dispatchers.IO) { Api.me() }
                    user = me.user
                    isDriverMode = me.user.isDriver
                } catch (_: Exception) { /* keep going with cached flags */ }
                refreshAll()
            }
        }
    }

    fun showToast(msg: String?) { toast = msg }

    fun <T> launch(block: suspend () -> T) {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                error = friendly(e)
            } finally {
                loading = false
            }
        }
    }

    private fun friendly(e: Exception): String = when (e) {
        is java.io.IOException -> "Connection problem. Offline maps still work."
        else -> e.message ?: "Something went wrong"
    }

    // ---------- auth ----------
    fun requestOtp(phone: String, onOtp: (String?) -> Unit) = launch {
        val res = Api.requestOtp(phone)
        withContext(Dispatchers.Main) { onOtp(res.otp) }
    }

    fun verifyOtp(phone: String, code: String, name: String?) = launch {
        val res = Api.verifyOtp(phone, code, name)
        storeToken(res.token, res.user)
    }

    private fun storeToken(tok: String, u: User) {
        token = tok
        user = u
        store.token = tok
        store.userName = u.name
        store.isDriver = u.isDriver
        isDriverMode = u.isDriver
        Api.configure(BuildConfig.API_BASE, tok)
        refreshAll()
    }

    fun logout() {
        pollJob?.cancel()
        token = null
        user = null
        activeRide = null
        rideHistory = emptyList()
        places = emptyList()
        store.clear()
        Api.configure(BuildConfig.API_BASE, null)
    }

    fun updateProfile(name: String? = null, language: String? = null) = launch {
        val res = Api.updateMe(name, language)
        user = res.user
    }

    // ---------- data ----------
    fun refreshAll() {
        refreshPlaces()
        refreshWallet()
        refreshHistory()
        checkActiveRide()
        refreshNearby()
    }

    fun refreshPlaces() = launch {
        val res = Api.places()
        places = res.places
    }

    fun refreshNearby() = launch {
        val res = Api.nearbyDrivers(36.7538, 3.0588)
        nearbyDrivers = res.drivers
    }

    fun searchPlaces(q: String, onDone: (List<Place>) -> Unit) = launch {
        val res = Api.search(q, 36.7538, 3.0588)
        withContext(Dispatchers.Main) { onDone(res.results) }
    }

    fun addPlace(label: String, address: String, lat: Double, lng: Double, kind: String) = launch {
        Api.addPlace(label, address, lat, lng, kind)
        refreshPlaces()
    }

    fun removePlace(id: Long) = launch {
        Api.deletePlace(id)
        refreshPlaces()
    }

    fun getEstimate(pLat: Double, pLng: Double, dLat: Double, dLng: Double) = launch {
        val res = Api.estimate(pLat, pLng, dLat, dLng)
        estimateOptions = res.options
    }

    fun requestRide(
        vehicleClass: String,
        pickupLabel: String, pLat: Double, pLng: Double,
        dropoffLabel: String, dLat: Double, dLng: Double,
        payment: String,
    ) = launch {
        val res = Api.createRide(vehicleClass, pickupLabel, pLat, pLng, dropoffLabel, dLat, dLng, payment)
        activeRide = res.ride
        startPolling()
    }

    fun cancelRide(reason: String) = launch {
        activeRide?.let { r ->
            val res = Api.cancelRide(r.id, reason)
            activeRide = null
            pollJob?.cancel()
            refreshHistory()
            if (res.ride.status == "cancelled") showToast("Ride cancelled")
        }
    }

    fun checkActiveRide() = launch {
        val res = Api.rides("active")
        if (res.rides.isNotEmpty()) {
            activeRide = res.rides.first()
            startPolling()
        } else {
            activeRide = null
        }
    }

    fun refreshHistory() = launch {
        val res = Api.rides()
        rideHistory = res.rides
    }

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (activeRide != null && (activeRide?.status ?: "") !in setOf("completed", "cancelled")) {
                delay(2500)
                try {
                    withContext(Dispatchers.IO) { Api.tickRide(activeRide!!.id) }.let { res ->
                        activeRide = res.ride
                        if (res.ride.status == "completed") {
                            refreshHistory()
                            refreshWallet()
                            pollJob?.cancel()
                        }
                    }
                } catch (_: Exception) { /* transient network error; keep polling */ }
            }
        }
    }

    // ---------- wallet ----------
    fun refreshWallet() = launch {
        val res = Api.wallet()
        walletPoints = res.points
        walletUsd = res.approxUsd
        walletTx = res.transactions
    }

    fun topUp(code: String) = launch {
        val res = Api.topUp(code)
        showToast("Wallet topped up")
        refreshWallet()
    }

    fun sendPoints(phone: String, points: Int, pin: String) = launch {
        Api.sendPoints(phone, points, pin)
        showToast("Sent $points pts")
        refreshWallet()
    }

    // ---------- driver mode ----------
    fun enableDriverMode(carModel: String, carColor: String, plate: String) = launch {
        Api.driverSignup(carModel, carColor, plate, "economy")
        isDriverMode = true
        store.isDriver = true
        showToast("Driver mode enabled")
    }

    fun updateDriverOnline(online: Boolean) = launch {
        Api.driverOnline(online, 36.7538, 3.0588)
        driverOnline = online
    }

    // ---------- offline toggles ----------
    fun updateOfflineMapsReady(v: Boolean) { offlineMapsReady = v; store.offlineMapsReady = v }
    fun updateOfflineNetwork(v: Boolean) { offlineNetwork = v; store.offlineNetwork = v }
    fun updateRelayForOthers(v: Boolean) { relayForOthers = v; store.relayForOthers = v }
    fun updateWifiOnlyDownloads(v: Boolean) { wifiOnlyDownloads = v; store.wifiOnlyDownloads = v }
    fun updateSaveVisitedPlaces(v: Boolean) { saveVisitedPlaces = v; store.saveVisitedPlaces = v }
}
