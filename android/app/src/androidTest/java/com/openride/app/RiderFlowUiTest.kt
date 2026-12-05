package com.openride.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

/**
 * End-to-end UI tests on a real emulator against the live backend (CI starts it on the host).
 * Flow: login -> home -> search -> choose ride -> ride progress (bot simulation) -> completed.
 */
class RiderFlowUiTest {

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
        composeRule.onNodeWithText(text).assertIsDisplayed() // final assert with clear error
    }

    @Test
    fun fullRiderFlow_loginToCompletedRide() {
        // ---- Login (screen 1) ----
        waitForText("Ride anywhere.")
        composeRule.onNodeWithText("Continue").performClick()

        // OTP auto-filled in demo mode; Verify enabled
        waitForText("Enter the 6-digit code")
        composeRule.onNodeWithText("Verify").performClick()

        // ---- Home (screen 2) ----
        waitForText("Where are we going?")
        composeRule.onNodeWithTag("whereTo").performClick()

        // ---- Search (screen 3) ----
        waitForText("Search destination")
        composeRule.onNodeWithText("Home").performClick()

        // ---- Choose ride (screen 5) ----
        waitForText("Choose a ride")
        // wait for estimate options
        waitForText("Request Economy")

        // ---- Ride progress (screen 11) ----
        composeRule.onNodeWithText("Request Economy").performClick()
        waitForText("Driver is on the way")
        composeRule.onNodeWithTag("pickupPin").assertIsDisplayed()

        // Let the bot simulation advance (polling every 2.5s, RIDE_SPEED_MS=3000 in CI)
        waitForText("Trip completed", timeoutMs = 60000)
    }

    @Test
    fun activityShowsHistory() {
        // login
        waitForText("Ride anywhere.")
        composeRule.onNodeWithText("Continue").performClick()
        waitForText("Enter the 6-digit code")
        composeRule.onNodeWithText("Verify").performClick()

        waitForText("Where are we going?")
        composeRule.onNodeWithText("Activity").performClick()
        // seeded history for Amira has Home → Airport
        waitForText("Rebook")
    }

    @Test
    fun walletShowsBalanceAndTopUp() {
        waitForText("Ride anywhere.")
        composeRule.onNodeWithText("Continue").performClick()
        waitForText("Enter the 6-digit code")
        composeRule.onNodeWithText("Verify").performClick()

        waitForText("Where are we going?")
        composeRule.onNodeWithText("Wallet").performClick()
        waitForText("Recent activity")
        composeRule.onNodeWithTag("walletPoints").assertIsDisplayed()

        // Top up with the seeded voucher
        composeRule.onNodeWithText("Top up").performClick()
        composeRule.onNodeWithTag("voucherField").performTextInput("WELCOME")
        composeRule.onNodeWithText("Redeem").performClick()
        waitForText("Wallet topped up", timeoutMs = 20000)
    }

    @Test
    fun accountAndOfflineScreens() {
        waitForText("Ride anywhere.")
        composeRule.onNodeWithText("Continue").performClick()
        waitForText("Enter the 6-digit code")
        composeRule.onNodeWithText("Verify").performClick()

        waitForText("Where are we going?")
        composeRule.onNodeWithText("Account").performClick()
        waitForText("Offline maps")
        composeRule.onNodeWithText("Offline maps", useUnmergedTree = true).performClick()
        waitForText("412 MB used")

        composeRule.onNodeWithText("‹ Back").performClick()
        composeRule.onNodeWithText("Offline network").performClick()
        waitForText("2 hops · good link")
    }
}
