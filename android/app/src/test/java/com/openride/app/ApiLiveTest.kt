package com.openride.app

import com.openride.app.data.Api
import com.openride.app.data.ApiException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests that run on the JVM against a LIVE backend (CI starts it on 10.0.2.2:3000).
 * These exercise the exact client the app uses — serialization, auth, ride lifecycle.
 */
class ApiLiveTest {

    private fun setup() {
        // On the host JVM (unit tests) localhost; on the emulator 10.0.2.2 maps to the host.
        val base = System.getenv("OPENRIDE_API_BASE") ?: "http://localhost:3000"
        Api.configure(base, null)
    }

    @Test
    fun healthAndOtpFlow() = runBlocking {
        setup()
        val phone = "+213555777101"
        val otp = Api.requestOtp(phone)
        assertTrue(otp.sent)
        // dev mode returns the code so tests can verify
        val code = otp.otp ?: throw IllegalStateException("backend must run in dev mode (returns otp)")
        val auth = Api.verifyOtp(phone, code, "Unit Tester")
        assertTrue(auth.token.length > 20)
        assertEquals("Unit Tester", auth.user.name)
        assertEquals(100, auth.user.walletPoints) // referral bonus

        // token works
        Api.token = auth.token
        val me = Api.me()
        assertEquals(phone, me.user.phone)
    }

    @Test
    fun wrongOtpRejected() = runBlocking {
        setup()
        Api.token = null
        val phone = "+213555777102"
        Api.requestOtp(phone)
        var threw = false
        try {
            Api.verifyOtp(phone, "000000")
        } catch (e: ApiException) {
            threw = true
            assertEquals(401, e.code)
        }
        assertTrue(threw)
    }

    @Test
    fun estimateAndRideLifecycle() = runBlocking {
        setup()
        // login fresh user
        val phone = "+213555777103"
        val otp = Api.requestOtp(phone)
        val auth = Api.verifyOtp(phone, otp.otp!!, "Lifecycle Tester")
        Api.token = auth.token

        val est = Api.estimate(36.7621, 3.0493, 36.6979, 3.2154)
        assertTrue(est.distanceKm > 15)
        assertEquals(4, est.options.size)
        val economy = est.options.first { it.vehicleClass == "economy" }
        val xl = est.options.first { it.vehicleClass == "xl" }
        assertTrue(economy.priceMax < xl.priceMin)

        val ride = Api.createRide(
            "economy", "Home", 36.7621, 3.0493, "Airport", 36.6979, 3.2154, "cash",
        ).ride
        assertTrue(ride.id > 0)
        assertTrue(Regex("\\d{4}").matches(ride.pickupPin))
        assertEquals("accepted", ride.status)

        // cancel it (fast path for unit test)
        val cancelled = Api.cancelRide(ride.id, "unit test")
        assertEquals("cancelled", cancelled.ride.status)
    }

    @Test
    fun placesCrud() = runBlocking {
        setup()
        val phone = "+213555777104"
        val otp = Api.requestOtp(phone)
        val auth = Api.verifyOtp(phone, otp.otp!!, "Places Tester")
        Api.token = auth.token

        val created = Api.addPlace("Test Gym", "Test Address", 36.75, 3.03, "saved").place
        assertEquals("Test Gym", created.label)

        val list = Api.places().places
        assertTrue(list.any { it.label == "Test Gym" })

        Api.deletePlace(created.id)
        val after = Api.places().places
        assertTrue(after.none { it.label == "Test Gym" })
    }
}
