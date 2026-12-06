package com.openride.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class User(
    val id: Long,
    val phone: String,
    val name: String,
    val rating: Double,
    val trips: Int,
    val language: String = "English",
    @SerialName("is_driver") val isDriver: Boolean = false,
    @SerialName("wallet_points") val walletPoints: Int = 0,
)

@Serializable
data class Place(
    val id: Long,
    @SerialName("user_id") val userId: Long? = null,
    val label: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val kind: String = "poi",
    val visits: Int = 0,
    val minutes: Int? = null,
    @SerialName("distance_km") val distanceKm: Double? = null,
)

@Serializable
data class Driver(
    val id: Long,
    val name: String,
    @SerialName("car_model") val carModel: String,
    @SerialName("car_color") val carColor: String,
    val plate: String,
    @SerialName("vehicle_class") val vehicleClass: String,
    val rating: Double,
    val trips: Int,
    val languages: String = "",
    val online: Int = 0,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    @SerialName("distance_km") val distanceKm: Double? = null,
    @SerialName("eta_min") val etaMin: Int? = null,
)

@Serializable
data class RideOption(
    @SerialName("vehicle_class") val vehicleClass: String,
    val label: String,
    val seats: Int,
    @SerialName("eta_min") val etaMin: Int,
    @SerialName("price_min") val priceMin: Double,
    @SerialName("price_max") val priceMax: Double,
)

@Serializable
data class EstimateResponse(
    @SerialName("distance_km") val distanceKm: Double,
    @SerialName("duration_min") val durationMin: Int,
    val options: List<RideOption>,
)

@Serializable
data class Ride(
    val id: Long,
    @SerialName("rider_id") val riderId: Long,
    @SerialName("driver_id") val driverId: Long? = null,
    @SerialName("vehicle_class") val vehicleClass: String,
    val status: String,
    @SerialName("pickup_label") val pickupLabel: String,
    @SerialName("pickup_lat") val pickupLat: Double,
    @SerialName("pickup_lng") val pickupLng: Double,
    @SerialName("dropoff_label") val dropoffLabel: String,
    @SerialName("dropoff_lat") val dropoffLat: Double,
    @SerialName("dropoff_lng") val dropoffLng: Double,
    @SerialName("distance_km") val distanceKm: Double,
    @SerialName("duration_min") val durationMin: Int,
    @SerialName("price_min") val priceMin: Double,
    @SerialName("price_max") val priceMax: Double,
    @SerialName("final_price") val finalPrice: Double? = null,
    @SerialName("payment_method") val paymentMethod: String = "cash",
    @SerialName("eta_min") val etaMin: Int = 3,
    @SerialName("pickup_pin") val pickupPin: String = "",
    @SerialName("requested_at") val requestedAt: Long = 0,
    @SerialName("completed_at") val completedAt: Long? = null,
    val driver: Driver? = null,
)

@Serializable
data class Message(
    val id: Long,
    @SerialName("ride_id") val rideId: Long,
    val sender: String,
    val text: String,
    @SerialName("created_at") val createdAt: Long,
)

@Serializable
data class WalletTx(
    val id: Long,
    val type: String,
    // Backend stores REAL (e.g. -20.40 from seeded ride history); accept both
    // integer and decimal JSON numbers and round to whole points.
    val points: Double,
    val note: String,
    @SerialName("created_at") val createdAt: Long,
) {
    val pointsInt: Int get() = points.toInt()
}

// Response wrappers
@Serializable data class OtpResponse(val sent: Boolean, val otp: String? = null)
@Serializable data class AuthResponse(val token: String, val user: User)
@Serializable data class MeResponse(val user: User)
@Serializable data class PlacesResponse(val places: List<Place>)
@Serializable data class PlaceResponse(val place: Place)
@Serializable data class SearchResponse(val results: List<Place>)
@Serializable data class NearbyDriversResponse(val count: Int, val drivers: List<Driver>)
@Serializable data class RidesResponse(val rides: List<Ride>)
@Serializable data class RideResponse(val ride: Ride)
@Serializable data class MessagesResponse(val messages: List<Message>)
@Serializable data class WalletResponse(val points: Int, @SerialName("approx_usd") val approxUsd: Double, val transactions: List<WalletTx>)
@Serializable data class PointsResponse(val points: Int)
@Serializable data class DriverResponse(val driver: Driver)
@Serializable data class DriverEarnings(val today: TripSummary, val total: TripSummary, val rides: List<Ride>)
@Serializable data class TripSummary(val trips: Int, val total: Double)
@Serializable data class OkResponse(val ok: Boolean = false)
@Serializable data class ErrorResponse(val error: String)

// Driver request rows (rider name embedded)
@Serializable
data class DriverRequest(
    val id: Long,
    @SerialName("rider_name") val riderName: String,
    @SerialName("rider_rating") val riderRating: Double,
    @SerialName("pickup_label") val pickupLabel: String,
    @SerialName("dropoff_label") val dropoffLabel: String,
    @SerialName("distance_km") val distanceKm: Double,
    @SerialName("price_min") val priceMin: Double,
    @SerialName("price_max") val priceMax: Double,
)
@Serializable data class DriverRequestsResponse(val requests: List<DriverRequest>)
