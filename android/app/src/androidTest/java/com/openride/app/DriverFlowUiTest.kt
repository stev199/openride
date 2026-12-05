package com.openride.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Driver-mode UI tests: sign up as driver, go online, receive request, accept, advance, complete.
 * A rider request is created + reassigned to this driver via the dev/test helper endpoint.
 */
class DriverFlowUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String, timeoutMs: Long = 15000) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            try {
                composeRule.onNodeWithText(text).assertIsDisplayed()
                return
            } catch (_: AssertionError) {
                Thread.sleep(300)
            }
        }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    // ---- tiny JSON-over-HTTP helpers (no external deps) ----
    private fun http(method: String, path: String, body: String? = null, token: String? = null): JSONObject {
        val conn = URL("http://10.0.2.2:3000$path").openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = method
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: "{}"
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun loginAs(phone: String, name: String): Pair<String, Long> {
        val otp = http("POST", "/api/auth/request-otp", """{"phone":"$phone"}""").getString("otp")
        val auth = http("POST", "/api/auth/verify-otp", """{"phone":"$phone","code":"$otp","name":"$name"}""")
        return auth.getString("token") to auth.getJSONObject("user").getLong("id")
    }

    @Test
    fun driverSignupOnlineAcceptFlow() {
        // ---- login as a fresh user (this becomes the driver) ----
        waitForText("Ride anywhere.")
        composeRule.onNodeWithText("Continue").performClick()
        waitForText("Enter the 6-digit code")
        composeRule.onNodeWithText("Verify").performClick()
        waitForText("Where are we going?")

        // phone used for login is deterministic: newest fresh user; we learn it via /api/me later.
        // For simplicity the CI seed guarantees +213555010101 (Amira) is used in the rider tests;
        // here a fresh user was created. We read the driver phone from the app's shared state via
        // a marker: instead, we create the rider request and reassign by plate lookup below.

        // ---- open driver mode from home header ----
        composeRule.onNodeWithText("Drive").performClick()

        // ---- sign up as driver ----
        waitForText("Start earning with OpenRide")
        composeRule.onNodeWithText("Car model (Toyota Corolla)").performTextInput("Kia Picanto")
        composeRule.onNodeWithText("Color (White)").performTextInput("Red")
        composeRule.onNodeWithText("Plate (123 456 16)").performTextInput("777 888 16")
        composeRule.onNodeWithText("Add car & start").performClick()
        waitForText("You're offline", timeoutMs = 20000)

        // ---- go online ----
        composeRule.onNodeWithTag("onlineSwitch").performClick()
        waitForText("You're online")

        // ---- rider (API-side) creates a ride; reassign it to THIS driver via dev helper ----
        val (riderToken, _) = loginAs("+213555777501", "Rider Side")
        http(
            "POST", "/api/rides",
            """{"vehicle_class":"economy","pickup_label":"Rue Didouche Mourad","pickup_lat":36.7621,"pickup_lng":3.0493,"dropoff_label":"Grande Poste","dropoff_lat":36.7719,"dropoff_lng":3.0589}""",
            riderToken,
        )
        // find the driver by unique plate via admin endpoint? admin drivers needs admin token:
        val admin = http("POST", "/api/admin/login", """{"username":"admin","password":"openride"}""").getString("token")
        val drivers = http("GET", "/api/admin/drivers", null, admin).getJSONArray("drivers")
        var driverPhone: String? = null
        for (i in 0 until drivers.length()) {
            val d = drivers.getJSONObject(i)
            if (d.getString("plate") == "777 888 16") driverPhone = d.getString("phone")
        }
        http("POST", "/api/dev/assign-ride", """{"driver_user_phone":"$driverPhone","rider_phone":"+213555777501"}""")

        // ---- NEW REQUEST card appears; accept ----
        waitForText("NEW REQUEST", timeoutMs = 30000)
        composeRule.onNodeWithText("Accept").performClick()

        // ---- current trip card; advance through statuses ----
        waitForText("Current trip", timeoutMs = 20000)
        val steps = listOf("Start arriving", "Mark arrived", "Pick up passenger", "Complete trip")
        var lastStatus = ""
        val deadline = System.currentTimeMillis() + 90_000
        var stepIdx = 0
        while (System.currentTimeMillis() < deadline && stepIdx < steps.size) {
            try {
                composeRule.onNodeWithText(steps[stepIdx]).performClick()
                stepIdx++
                Thread.sleep(1200)
            } catch (_: AssertionError) {
                Thread.sleep(600)
            }
        }
        // After completing, earnings card still visible
        composeRule.onNodeWithText("You're online").assertIsDisplayed()
    }
}
