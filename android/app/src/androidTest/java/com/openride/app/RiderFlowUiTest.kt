package com.openride.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

/**
 * End-to-end UI tests on a real emulator against the live backend (CI starts it on the host).
 * Login uses the seeded demo rider +213 555 010 101 (has saved places + history + wallet).
 */
class RiderFlowUiTest {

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
        // Final: node may exist but be partially off-screen; existence is enough for progress,
        // but display assertion is the strict contract — report both.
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

    /** Login helper: types the demo phone, continues, waits for OTP auto-fill, verifies.
     *  Handles the already-logged-in state (previous test in same process kept the token). */
    private fun login() {
        // Safety: cancel any active ride left over from a previous test (API-side),
        // otherwise the app navigates straight to the ride screen and home never shows.
        cancelActiveRidesApi("+213555010101")
        // If a previous test already logged in, the app starts at home — verify the session works.
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 20000) {
            if (composeRule.onAllNodesWithText("Ride anywhere.").fetchSemanticsNodes().isNotEmpty()) break
            if (composeRule.onAllNodesWithText("Where are we going?").fetchSemanticsNodes().isNotEmpty()) return // already logged in
            composeRule.runOnIdle { }
            Thread.sleep(250)
        }
        composeRule.onNodeWithTag("phoneField").performTextInput("555010101")
        composeRule.onNodeWithText("Continue").performClick()
        waitForText("Enter the 6-digit code")
        // OTP auto-fills via dev mode response; wait until Verify is enabled by polling the field
        waitForText("Verify")
        // ensure the code field got auto-filled (pendingOtp arrives async)
        val deadline = System.currentTimeMillis() + 10000
        while (System.currentTimeMillis() < deadline) {
            try {
                composeRule.onNodeWithText("Verify").performClick()
                composeRule.waitForIdle()
                if (composeRule.onAllNodesWithText("Where are we going?").fetchSemanticsNodes().isNotEmpty()) return
            } catch (_: AssertionError) { /* Verify may be disabled until code arrives */ }
            Thread.sleep(400)
        }
        error("Login did not complete in time")
    }

    /** Cancels any active ride for the given phone via the API (test isolation). */
    private fun cancelActiveRidesApi(phone: String) {
        try {
            val conn = java.net.URL("http://10.0.2.2:3000/api/auth/request-otp").openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.outputStream.use { it.write("""{"phone":"$phone"}""".toByteArray()) }
            val otp = org.json.JSONObject(conn.inputStream.bufferedReader().readText()).getString("otp")
            conn.disconnect()

            val conn2 = java.net.URL("http://10.0.2.2:3000/api/auth/verify-otp").openConnection() as java.net.HttpURLConnection
            conn2.requestMethod = "POST"
            conn2.setRequestProperty("Content-Type", "application/json")
            conn2.doOutput = true
            conn2.outputStream.use { it.write("""{"phone":"$phone","code":"$otp"}""".toByteArray()) }
            val token = org.json.JSONObject(conn2.inputStream.bufferedReader().readText()).getString("token")
            conn2.disconnect()

            val conn3 = java.net.URL("http://10.0.2.2:3000/api/rides?status=active").openConnection() as java.net.HttpURLConnection
            conn3.setRequestProperty("Authorization", "Bearer $token")
            val rides = org.json.JSONObject(conn3.inputStream.bufferedReader().readText()).getJSONArray("rides")
            conn3.disconnect()
            for (i in 0 until rides.length()) {
                val id = rides.getJSONObject(i).getLong("id")
                val conn4 = java.net.URL("http://10.0.2.2:3000/api/rides/$id/cancel").openConnection() as java.net.HttpURLConnection
                conn4.requestMethod = "POST"
                conn4.setRequestProperty("Content-Type", "application/json")
                conn4.setRequestProperty("Authorization", "Bearer $token")
                conn4.doOutput = true
                conn4.outputStream.use { it.write("""{"reason":"test cleanup"}""".toByteArray()) }
                conn4.inputStream.bufferedReader().readText()
                conn4.disconnect()
            }
        } catch (_: Exception) {
            // best-effort cleanup only
        }
    }

    private fun waitForTextContaining(text: String, timeoutMs: Long) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            try {
                composeRule.onNodeWithText(text, substring = true).assertIsDisplayed()
                return
            } catch (_: AssertionError) {
                composeRule.runOnIdle { }
                Thread.sleep(250)
            }
        }
        composeRule.onNodeWithText(text, substring = true).assertIsDisplayed()
    }

    /** Creates a fresh single-use voucher via the admin API so the wallet test
     *  never depends on the state of the seeded WELCOME voucher. */
    private fun freshVoucherCode(): String {
        val code = "CI" + (System.currentTimeMillis() % 100000000)
        val login = java.net.URL("http://10.0.2.2:3000/api/admin/login").openConnection() as java.net.HttpURLConnection
        login.requestMethod = "POST"
        login.setRequestProperty("Content-Type", "application/json")
        login.doOutput = true
        login.outputStream.use { it.write("""{"username":"admin","password":"openride"}""".toByteArray()) }
        val adminToken = org.json.JSONObject(login.inputStream.bufferedReader().readText()).getString("token")
        login.disconnect()

        val create = java.net.URL("http://10.0.2.2:3000/api/admin/vouchers").openConnection() as java.net.HttpURLConnection
        create.requestMethod = "POST"
        create.setRequestProperty("Content-Type", "application/json")
        create.setRequestProperty("Authorization", "Bearer $adminToken")
        create.doOutput = true
        create.outputStream.use { it.write("""{"code":"$code","points":100}""".toByteArray()) }
        val created = org.json.JSONObject(create.inputStream.bufferedReader().readText()).getJSONObject("voucher").getString("code")
        create.disconnect()
        return created
    }

    @Test
    fun fullRiderFlow_loginToCompletedRide() {
        login()

        // ---- Home (screen 2) ----
        waitForText("Where are we going?")
        composeRule.onNodeWithTag("whereTo").performClick()

        // ---- Search (screen 3) ----
        waitForText("Search destination")
        // Results load async from the API — wait for the row itself before clicking
        // (the placeholder alone doesn't mean results are rendered yet).
        waitForText("Airport Houari Boumediene")
        composeRule.onNodeWithText("Airport Houari Boumediene").performClick()

        // ---- Choose ride (screen 5) ----
        waitForText("Choose a ride")
        waitForText("Request Economy")

        // ---- Ride progress (screen 11) ----
        composeRule.onNodeWithText("Request Economy").performClick()
        waitForTextContaining("on the way", timeoutMs = 20000)
        composeRule.onNodeWithTag("pickupPin").assertIsDisplayed()

        // Bot simulation advances the ride (poll 2.5s; backend RIDE_SPEED_MS=3000)
        // Text is "Trip completed · $xx.xx" -> substring match
        waitForTextContaining("Trip completed", timeoutMs = 90000)
    }

    @Test
    fun activityShowsHistory() {
        login()
        waitForText("Where are we going?")
        composeRule.onNodeWithText("Activity").performClick()
        // History grows across test runs on a shared CI db, so several rows may
        // show a Rebook button — any one of them proves the screen rendered.
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 20000) {
            if (composeRule.onAllNodesWithText("Rebook").fetchSemanticsNodes().isNotEmpty()) return
            composeRule.runOnIdle { }
            Thread.sleep(250)
        }
        error("History did not show any Rebook button in time")
    }

    @Test
    fun walletShowsBalanceAndTopUp() {
        login()
        waitForText("Where are we going?")
        composeRule.onNodeWithText("Wallet").performClick()
        waitForText("Recent activity")
        composeRule.onNodeWithTag("walletPoints").assertIsDisplayed()

        // Top up with a fresh voucher created via the admin API (state-independent)
        val voucher = freshVoucherCode()
        composeRule.onNodeWithText("Top up").performClick()
        composeRule.onNodeWithTag("voucherField").performTextInput(voucher)
        composeRule.onNodeWithText("Redeem").performClick()
        waitForText("Wallet topped up", timeoutMs = 20000)
    }

    @Test
    fun accountAndOfflineScreens() {
        login()
        waitForText("Where are we going?")
        composeRule.onNodeWithText("Account").performClick()
        waitForText("Offline maps")
        composeRule.onNodeWithText("Offline maps", useUnmergedTree = true).performClick()
        waitForText("412 MB used")

        composeRule.onNodeWithText("‹ Back").performClick()
        composeRule.waitForIdle()
        // Two rows contain "Offline": "Offline maps" and "Offline network" — use exact node lookups
        Thread.sleep(500)
        composeRule.onNodeWithText("Offline network", useUnmergedTree = true).performClick()
        waitForText("2 hops · good link")
    }
}
