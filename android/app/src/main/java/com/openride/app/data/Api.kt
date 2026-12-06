package com.openride.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL


/**
 * Minimal HTTP + kotlinx-serialization API client. Zero external deps for networking:
 * HttpURLConnection keeps the APK small and the build fast.
 */
class ApiException(val code: Int, message: String) : Exception(message)

object Api {
    var baseUrl: String = "http://10.0.2.2:3000"
    var token: String? = null

    /** Set to true by release builds to enable live-URL discovery on failure. */
    var allowDiscovery: Boolean? = null

    /** Public discovery file for the always-on demo backend (gh-pages). */
    const val LIVE_URL_JSON = "https://stev199.github.io/openride/demo-live/api-url.json"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun configure(base: String, tok: String?) {
        baseUrl = base.trimEnd('/')
        token = tok
    }

    private fun <T> parse(body: String, deserializer: DeserializationStrategy<T>): T =
        json.decodeFromString(deserializer, body)

    /**
     * The demo backend runs on a GitHub Actions runner behind a rotating public
     * tunnel URL (fresh every ~6h). The current URL is published at
     * LIVE_URL_JSON; when the saved/default base becomes unreachable we re-read
     * that file and retry once against the new URL.
     */
    private var liveUrlChecked = false

    private fun refreshLiveUrl(): Boolean {
        liveUrlChecked = true
        // Only release builds bootstrap from the placeholder base and need
        // discovery. Debug builds always use the configured base (CI emulator
        // uses 10.0.2.2) and must never be redirected to the public demo.
        if (allowDiscovery != true) return false
        return try {
            val conn = URL(LIVE_URL_JSON).openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 10_000
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val newUrl = Regex("\"apiUrl\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            if (newUrl != null && newUrl != baseUrl) {
                Log.i("OpenRide.Api", "live backend moved: $baseUrl -> $newUrl")
                baseUrl = newUrl
                true
            } else newUrl != null
        } catch (e: Exception) {
            Log.w("OpenRide.Api", "live URL lookup failed: ${e.message}")
            false
        }
    }

    fun <T> request(
        method: String,
        path: String,
        body: String? = null,
        deserializer: DeserializationStrategy<T>,
    ): T {
        val url = URL("$baseUrl$path")
        val conn = url.openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "application/json")
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try { parse(text, ErrorResponse.serializer()).error } catch (_: Exception) { "HTTP $code" }
                throw ApiException(code, msg)
            }
            parse(text, deserializer)
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            // primary base unreachable -> the tunnel probably rotated; rediscover and retry once
            if (!liveUrlChecked && refreshLiveUrl()) {
                return request(method, path, body, deserializer)
            }
            Log.w("OpenRide.Api", "request failed: ${e.message}")
            throw IOException("Network error: ${e.message}")
        } finally {
            conn.disconnect()
        }
    }

    inline fun <reified T> call(method: String, path: String, body: String? = null): T =
        request(method, path, body, json.serializersModule.serializer<T>())

    // Typed helpers used by the app
    fun requestOtp(phone: String): OtpResponse = call("POST", "/api/auth/request-otp", "{\"phone\":\"$phone\"}")
    fun verifyOtp(phone: String, code: String, name: String? = null): AuthResponse = call(
        "POST", "/api/auth/verify-otp",
        buildString {
            append("{\"phone\":\"$phone\",\"code\":\"$code\"")
            if (name != null) append(",\"name\":\"${name.replace("\"", "\\\"")}\"")
            append("}")
        },
    )
    fun me(): MeResponse = call("GET", "/api/me")
    fun updateMe(name: String? = null, language: String? = null): MeResponse {
        val parts = mutableListOf<String>()
        if (name != null) parts += "\"name\":\"${name.replace("\"", "\\\"")}\""
        if (language != null) parts += "\"language\":\"$language\""
        val body = if (parts.isEmpty()) "{}" else "{${parts.joinToString(",")}}"
        return call("POST", "/api/me", body)
    }
    fun places(): PlacesResponse = call("GET", "/api/places")
    fun addPlace(label: String, address: String, lat: Double, lng: Double, kind: String): PlaceResponse = call(
        "POST", "/api/places",
        "{\"label\":\"${label.replace("\"", "\\\"")}\",\"address\":\"${address.replace("\"", "\\\"")}\",\"lat\":$lat,\"lng\":$lng,\"kind\":\"$kind\"}",
    )
    fun deletePlace(id: Long): OkResponse = call("DELETE", "/api/places/$id")
    fun search(q: String, lat: Double, lng: Double): SearchResponse =
        call("GET", "/api/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}&lat=$lat&lng=$lng")
    fun estimate(pLat: Double, pLng: Double, dLat: Double, dLng: Double): EstimateResponse = call(
        "POST", "/api/estimate",
        "{\"pickup_lat\":$pLat,\"pickup_lng\":$pLng,\"dropoff_lat\":$dLat,\"dropoff_lng\":$dLng}",
    )
    fun nearbyDrivers(lat: Double, lng: Double): NearbyDriversResponse = call("GET", "/api/drivers/nearby?lat=$lat&lng=$lng")
    fun createRide(
        vehicleClass: String, pickupLabel: String, pLat: Double, pLng: Double,
        dropoffLabel: String, dLat: Double, dLng: Double, payment: String,
    ): RideResponse = call(
        "POST", "/api/rides",
        "{\"vehicle_class\":\"$vehicleClass\",\"pickup_label\":\"${pickupLabel.replace("\"", "\\\"")}\",\"pickup_lat\":$pLat,\"pickup_lng\":$pLng,\"dropoff_label\":\"${dropoffLabel.replace("\"", "\\\"")}\",\"dropoff_lat\":$dLat,\"dropoff_lng\":$dLng,\"payment_method\":\"$payment\"}",
    )
    fun rides(status: String? = null): RidesResponse = call("GET", "/api/rides" + (status?.let { "?status=$it" } ?: ""))
    fun ride(id: Long): RideResponse = call("GET", "/api/rides/$id")
    fun tickRide(id: Long): RideResponse = call("POST", "/api/rides/$id/tick", "{}")
    fun cancelRide(id: Long, reason: String): RideResponse = call("POST", "/api/rides/$id/cancel", "{\"reason\":\"$reason\"}")
    fun messages(rideId: Long): MessagesResponse = call("GET", "/api/rides/$rideId/messages")
    fun sendMessage(rideId: Long, text: String): MessagesResponse = call("POST", "/api/rides/$rideId/messages", "{\"text\":\"${text.replace("\"", "\\\"")}\"}")
    fun wallet(): WalletResponse = call("GET", "/api/wallet")
    fun topUp(voucher: String): PointsResponse = call("POST", "/api/wallet/topup", "{\"voucher\":\"$voucher\"}")
    fun sendPoints(phone: String, points: Int, pin: String): PointsResponse =
        call("POST", "/api/wallet/send", "{\"phone\":\"$phone\",\"points\":$points,\"pin\":\"$pin\"}")
    fun setPin(pin: String): OkResponse = call("POST", "/api/wallet/pin", "{\"pin\":\"$pin\"}")

    // Driver endpoints
    fun driverMe(): DriverResponse = call("GET", "/api/driver/me")
    fun driverSignup(carModel: String, carColor: String, plate: String, vehicleClass: String): DriverResponse = call(
        "POST", "/api/driver/signup",
        "{\"car_model\":\"${carModel.replace("\"", "\\\"")}\",\"car_color\":\"$carColor\",\"plate\":\"$plate\",\"vehicle_class\":\"$vehicleClass\"}",
    )
    fun driverOnline(online: Boolean, lat: Double? = null, lng: Double? = null): DriverResponse {
        val latStr = lat?.toString() ?: "null"
        val lngStr = lng?.toString() ?: "null"
        return call("POST", "/api/driver/online", "{\"online\":$online,\"lat\":$latStr,\"lng\":$lngStr}")
    }
    fun driverRequests(): DriverRequestsResponse = call("GET", "/api/driver/requests")
    fun driverAccept(rideId: Long): RideResponse = call("POST", "/api/driver/rides/$rideId/accept", "{}")
    fun driverDecline(rideId: Long): RideResponse = call("POST", "/api/driver/rides/$rideId/decline", "{}")
    fun driverStatus(rideId: Long): RideResponse = call("POST", "/api/driver/status", "{\"ride_id\":$rideId}")
    fun driverEarnings(): DriverEarnings = call("GET", "/api/driver/earnings")
}
