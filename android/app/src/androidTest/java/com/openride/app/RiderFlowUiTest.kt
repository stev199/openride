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
        composeRule.onNodeWithText(text).assertIsDisplayed() // final assert with clear error
    }

    /** Login helper: types the demo phone, continues, waits for OTP auto-fill, verifies. */
    private fun login() {
        waitForText("Ride anywhere.")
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

    @Test
    fun fullRiderFlow_loginToCompletedRide() {
        login()

        // ---- Home (screen 2) ----
        waitForText("Where are we going?")
        composeRule.onNodeWithTag("whereTo").performClick()

        // ---- Search (screen 3) ----
        waitForText("Search destination")
        composeRule.onNodeWithText("Airport").performClick()

        // ---- Choose ride (screen 5) ----
        waitForText("Choose a ride")
        waitForText("Request Economy")

        // ---- Ride progress (screen 11) ----
        composeRule.onNodeWithText("Request Economy").performClick()
        waitForTextContaining("on the way", timeoutMs = 20000)
        composeRule.onNodeWithTag("pickupPin").assertIsDisplayed()

        // Bot simulation advances the ride (poll 2.5s; backend RIDE_SPEED_MS=3000)
        waitForText("Trip completed", timeoutMs = 90000)
    }

    @Test
    fun activityShowsHistory() {
        login()
        waitForText("Where are we going?")
        composeRule.onNodeWithText("Activity").performClick()
        waitForText("Rebook")
    }

    @Test
    fun walletShowsBalanceAndTopUp() {
        login()
        waitForText("Where are we going?")
        composeRule.onNodeWithText("Wallet").performClick()
        waitForText("Recent activity")
        composeRule.onNodeWithTag("walletPoints").assertIsDisplayed()

        // Top up with the seeded voucher (unused per test db)
        composeRule.onNodeWithText("Top up").performClick()
        composeRule.onNodeWithTag("voucherField").performTextInput("WELCOME")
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
        composeRule.onNodeWithText("Offline network", useUnmergedTree = true).performClick()
        waitForText("2 hops · good link")
    }
}
