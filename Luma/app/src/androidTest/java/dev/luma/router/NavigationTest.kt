package dev.luma.router

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.luma.router.domain.Slots
import org.junit.*

class NavigationTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun waitText(text:String) {
        ui.waitUntil(20000) {ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun navigateAndLimit() {
        waitText("Skip")
        ui.onNodeWithText("Skip").performClick()
        waitText("Choose your first AI")
        ui.onNodeWithContentDescription("Accounts").performClick()
        waitText("Add account")
        repeat(2) { i ->
            ui.onNodeWithText("Add account").performClick()
            ui.onNodeWithText("Save profile").performScrollTo().performClick()
            waitText("${i+1} / 2 PROFILES")
        }
        ui.onNodeWithText("Add account").performClick()
        ui.onNodeWithText(Slots.full).assertExists()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithContentDescription("Routing").performClick()
        waitText("MAIN AI")
        ui.onNodeWithContentDescription("Dashboard").performClick()
        waitText("LOCAL REQUEST BUDGET")
    }
}
