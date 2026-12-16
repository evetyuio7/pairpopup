package dev.luma.router

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.luma.router.domain.Slots
import org.junit.*
import kotlinx.coroutines.*
import dev.luma.router.data.*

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
        ui.onNodeWithText("Try the simulator").performScrollTo().performClick()
        ui.onNodeWithText("Confirm").performClick()
        waitText("What are we working on?")
        val repo=(ui.activity.application as Luma).repo
        runBlocking(Dispatchers.IO) {
            val chat=repo.dao.latest()!!
            suspend fun send(prompt:String):Msg {
                repo.dispatcher.enqueue(chat,prompt)
                withTimeout(30000) { while(repo.dao.hasPending(chat)) delay(100) }
                return repo.dao.recent(chat,Long.MAX_VALUE).first()
            }
            val first=send("Project name is Violet")
            Assert.assertTrue(first.route.startsWith("1:lab/"))
            val second=send("Continue")
            Assert.assertTrue(second.route.startsWith("2:lab/"))
            Assert.assertTrue(repo.dao.packet(second.id)!!.body.contains("Violet"))
            Assert.assertTrue(repo.dao.trace(second.id)!!.divider.contains("Switched"))
            repo.simulator()
            repo.prefs.put("fault","partial")
            val final=send("Check interrupted response")
            Assert.assertTrue(final.route.startsWith("2:lab/"))
            Assert.assertNotNull(repo.dao.packet(final.id))
            val testToken=java.util.UUID.randomUUID().toString()
            repo.vault.put("test",testToken)
            Assert.assertEquals(testToken,repo.vault.get("test"))
            Assert.assertFalse(repo.vault.redact(testToken).contains(testToken))
            repo.wipe()
            Assert.assertEquals("",repo.vault.get("test"))
        }
    }
}
