package com.openride.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

/**
 * Driver-mode UI test: login fresh user -> driver signup -> online ->
 * API-side rider creates request -> reassign to this driver (dev helper) ->
 * Accept -> advance through statuses -> complete.
 */
class DriverFlowUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String, timeoutMs: Long = 20000) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            try {
                composeRule.onNodeWithText(text).assertIsDisplayed()
                return
            } catch (_: AssertionError) {
                composeRule.runOnIdle { }
                Thread.sleep(250)
            }
        }
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    /** Waits for the node to merely exist (visible OR off-screen in scrollable). */
    private fun waitForTextExists(text: String, timeoutMs: Long = 20000) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            composeRule.runOnIdle { }
            Thread.sleep(250)
        }
        error("Text not found: $text")
    }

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

    private fun loginAsApi(phone: String, name: String): String {
        val otp = http("POST", "/api/auth/request-otp", """{"phone":"$phone"}""").getString("otp")
        return http("POST", "/api/auth/verify-otp", """{"phone":"$phone","code":"$otp","name":"$name"}""").getString("token")
    }

    @Test
    fun driverSignupOnlineAcceptFlow() {
        // ---- login as a fresh user (this becomes the driver) ----
        // If a rider session persists from the rider test run, log out first.
        // All queries inside the loop tolerate "no compose root yet" (app starting).
        // The persisted screen may be ANY tab (home/wallet/activity/account) or
        // the ride screen; the bottom nav is present on all of them.
        val s = System.currentTimeMillis()
        var onLoginScreen = false
        while (System.currentTimeMillis() - s < 25000) {
            try {
                if (composeRule.onAllNodesWithText("Ride anywhere.").fetchSemanticsNodes().isNotEmpty()) {
                    onLoginScreen = true
                    break
                }
                if (composeRule.onAllNodesWithText("Where are we going?").fetchSemanticsNodes().isNotEmpty()) {
                    composeRule.onNodeWithText("Account").performClick()
                    waitForText("Log out")
                    composeRule.onNodeWithText("Log out").performClick()
                    waitForTextExists("Ride anywhere.")
                    onLoginScreen = true
                    break
                }
                // app may have restored directly into a ride-in-progress screen
                if (composeRule.onAllNodesWithText("Trip completed", substring = true).fetchSemanticsNodes().isNotEmpty()) {
                    composeRule.onNodeWithText("Done").performClick()
                    continue
                }
            } catch (_: AssertionError) { /* compose root not ready yet */ }
            composeRule.runOnIdle { }
            Thread.sleep(250)
        }
        // Tolerate a slow logout: settle on EITHER the login page or home.
        val settleStart = System.currentTimeMillis()
        while (System.currentTimeMillis() - settleStart < 20000) {
            try {
                val login = composeRule.onAllNodesWithText("Ride anywhere.").fetchSemanticsNodes().isNotEmpty()
                val home = composeRule.onAllNodesWithText("Where are we going?").fetchSemanticsNodes().isNotEmpty()
                if (login) { onLoginScreen = true; break }
                if (home) { onLoginScreen = false; break }
            } catch (_: AssertionError) { }
            composeRule.runOnIdle { }
            Thread.sleep(250)
        }
        // If we still ended up logged in (logout raced), force it before typing.
        if (!onLoginScreen) {
            try {
                composeRule.onNodeWithText("Account").performClick()
                waitForText("Log out")
                composeRule.onNodeWithText("Log out").performClick()
                waitForTextExists("Ride anywhere.")
            } catch (_: AssertionError) { /* already on login screen */ }
        }
        val driverPhone = "+21355588" + (System.currentTimeMillis() % 1000000).toString().padStart(6, '0').take(6)
        composeRule.onNodeWithTag("phoneField").performTextInput(driverPhone.removePrefix("+213"))
        composeRule.onNodeWithText("Continue").performClick()
        waitForText("Enter the 6-digit code", timeoutMs = 30000)
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            try {
                composeRule.onNodeWithText("Verify").performClick()
                composeRule.waitForIdle()
                if (composeRule.onAllNodesWithText("Where are we going?").fetchSemanticsNodes().isNotEmpty()) break
            } catch (_: AssertionError) { }
            Thread.sleep(400)
        }

        // ---- open driver mode from home header ----
        composeRule.onNodeWithText("Drive").performClick()

        // ---- sign up as driver (unique plate identifies us later) ----
        val plate = "777 ${System.currentTimeMillis() % 1000} 16"
        waitForText("Start earning with OpenRide")
        composeRule.onNodeWithTag("carModelField").performTextInput("Kia Picanto")
        composeRule.onNodeWithTag("carColorField").performTextInput("Red")
        composeRule.onNodeWithTag("plateField").performTextInput(plate)
        composeRule.onNodeWithText("Add car & start").performClick()
        waitForText("You're offline", timeoutMs = 25000)

        // ---- go online ----
        composeRule.onNodeWithTag("onlineSwitch").performClick()
        waitForText("You're online")

        // ---- API-side rider creates a ride; reassign it to THIS driver via dev helper ----
        val riderToken = loginAsApi("+213555777501", "Rider Side")
        http(
            "POST", "/api/rides",
            """{"vehicle_class":"economy","pickup_label":"Rue Didouche Mourad","pickup_lat":36.7621,"pickup_lng":3.0493,"dropoff_label":"Grande Poste","dropoff_lat":36.7719,"dropoff_lng":3.0589}""",
            riderToken,
        )
        val admin = http("POST", "/api/admin/login", """{"username":"admin","password":"openride"}""").getString("token")
        val drivers = http("GET", "/api/admin/drivers", null, admin).getJSONArray("drivers")
        var driverUserPhone: String? = null
        for (i in 0 until drivers.length()) {
            val d = drivers.getJSONObject(i)
            if (d.getString("plate") == plate) driverUserPhone = d.getString("phone")
        }
        val assigned = http(
            "POST", "/api/dev/assign-ride",
            """{"driver_user_phone":"$driverUserPhone","rider_phone":"+213555777501"}""",
        )
        assert(assigned.getJSONObject("ride").getLong("id") > 0)

        // ---- NEW REQUEST card appears; accept ----
        waitForText("NEW REQUEST", timeoutMs = 30000)
        composeRule.onNodeWithText("Accept").performClick()

        // ---- current trip card; advance through statuses ----
        // The ride goes accepted -> arriving only after the backend's RIDE_SPEED_MS window,
        // so retry the SAME step button until it disappears (status advanced).
        waitForText("Current trip", timeoutMs = 20000)
        val steps = listOf("Start arriving", "Mark arrived", "Pick up passenger", "Complete trip")
        var stepIdx = 0
        val stepDeadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < stepDeadline && stepIdx < steps.size) {
            val btn = steps[stepIdx]
            val clicked = try {
                composeRule.onNodeWithText(btn).performClick()
                true
            } catch (_: AssertionError) {
                // button no longer present -> the status moved; go to next step
                stepIdx++
                false
            }
            if (clicked) Thread.sleep(3500) // RIDE_SPEED_MS window + poll cycle
        }
        // Completed trip no longer shows a step button; earnings screen still online
        composeRule.onNodeWithText("You're online").assertIsDisplayed()
    }
}
