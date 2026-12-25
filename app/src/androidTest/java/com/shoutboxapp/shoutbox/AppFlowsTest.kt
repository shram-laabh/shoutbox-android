package com.shoutboxapp.shoutbox

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import com.shoutboxapp.shoutbox.data.auth.SessionManager
import com.shoutboxapp.shoutbox.data.auth.StoredSession
import com.shoutboxapp.shoutbox.testing.FakeServer
import com.shoutboxapp.shoutbox.testing.FakeServer.Companion.DEFAULT_CHANNEL
import com.shoutboxapp.shoutbox.testing.FakeServer.Companion.MY_ID
import com.shoutboxapp.shoutbox.testing.TestSetup
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

/**
 * The main flows, through the real MainActivity and screens, against [FakeServer] (testing/TestModules.kt swaps out
 * the server, database, Firebase and location). Run with `./gradlew connectedAndroidTest` on an emulator or phone.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
class AppFlowsTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject lateinit var server: FakeServer
    @Inject lateinit var session: SessionManager

    private var activity: ActivityScenario<MainActivity>? = null

    /** Starts the app, logged in as asha unless [signedIn] is false. [setUp] prepares the server first. */
    private fun startApp(signedIn: Boolean = true, setUp: FakeServer.() -> Unit = {}) {
        TestSetup.storedSession = if (signedIn) StoredSession("access-test", MY_ID, "asha") else null
        hilt.inject()
        if (signedIn) server.username = "asha"
        server.setUp()
        session.start() // ShoutboxApp does this when the app comes on screen; tests run without it
        activity = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun closeApp() {
        activity?.close()
        TestSetup.storedSession = null
    }

    private fun ComposeTestRule.waitFor(matcher: SemanticsMatcher) = waitUntilAtLeastOneExists(matcher, 10_000)

    /** Types [text], taps send, and waits until the server got it (the input then empties). */
    private fun send(text: String) {
        compose.onNodeWithTag("ChatMessage").performTextInput(text)
        compose.onNodeWithTag("SendChatButton").performClick()
        compose.waitUntil(10_000) { server.sent("sendMessage").any { it["text"]!!.jsonPrimitive.content == text } }
    }

    private fun openNearby() {
        compose.waitFor(hasTestTag("Channel-$DEFAULT_CHANNEL"))
        compose.onNodeWithTag("Channel-$DEFAULT_CHANNEL").performClick()
        compose.waitFor(hasTestTag("ChatScreen"))
    }

    @Test
    fun newUserSignsInChoosesAUsernameAndSeesTheChannels() {
        startApp(signedIn = false)
        compose.waitFor(hasTestTag("PhoneField"))
        compose.onNodeWithTag("PhoneField").performTextInput("9876543210")
        compose.onNodeWithTag("SendCodeButton").performClick()
        compose.waitFor(hasTestTag("CodeField"))
        compose.onNodeWithTag("CodeField").performTextInput("000000") // 6 digits: the app verifies by itself

        compose.waitFor(hasTestTag("UsernameField"))
        compose.onNodeWithTag("UsernameField").performTextInput("new_user")
        compose.onNodeWithTag("UsernameContinueButton").performClick()
        compose.waitFor(hasTestTag("UsernameConfirmButton")) // "usernames are permanent"
        compose.onNodeWithTag("UsernameConfirmButton").performClick()

        compose.waitFor(hasTestTag("Channel-$DEFAULT_CHANNEL"))
        assertEquals("firebase-test-token", server.sent("userAuth").single()["firebaseIdToken"]!!.jsonPrimitive.content)
        assertEquals("new_user", server.username)
    }

    @Test
    fun missedMessagesComeFromHistoryAndNewOnesAreSentAndReceived() {
        startApp {
            history[DEFAULT_CHANNEL] = mutableListOf(message("m1", DEFAULT_CHANNEL, "ravi", "Hello from history", 1000))
        }
        openNearby()
        compose.waitFor(hasText("Hello from history"))

        send("Hi there")
        compose.waitFor(hasText("Hi there") and hasTestTag("ChatMessage").not())

        server.push("message", server.message("m2", DEFAULT_CHANNEL, "ravi", "A live one", System.currentTimeMillis()))
        compose.waitFor(hasText("A live one"))
    }

    @Test
    fun aReplySendsReplyOfAndShowsTheQuote() {
        startApp {
            history[DEFAULT_CHANNEL] = mutableListOf(message("m1", DEFAULT_CHANNEL, "ravi", "Cricket at 6?", 1000))
        }
        openNearby()
        compose.waitFor(hasText("Cricket at 6?"))
        compose.onNodeWithText("Cricket at 6?").performTouchInput { longClick() }
        compose.waitFor(hasText("Reply"))
        compose.onNodeWithText("Reply").performClick()
        compose.waitFor(hasTestTag("ReplyBar"))

        send("Count me in")
        assertEquals("m1", server.sent("sendMessage").single()["replyOf"]!!.jsonPrimitive.content)
        compose.waitFor(hasTestTag("ReplyQuote"))
        compose.waitUntilDoesNotExist(hasTestTag("ReplyBar"), 5_000)
    }

    @Test
    fun blockingSomeoneHidesTheirMessages() {
        startApp {
            history[DEFAULT_CHANNEL] = mutableListOf(
                message("m1", DEFAULT_CHANNEL, "ravi", "Buy my stuff", 1000),
                message("m2", DEFAULT_CHANNEL, "meena", "Nice weather", 2000, senderId = "88"),
            )
        }
        openNearby()
        compose.waitFor(hasText("Buy my stuff"))
        compose.onNodeWithText("Buy my stuff").performTouchInput { longClick() }
        compose.waitFor(hasText("Block ravi"))
        compose.onNodeWithText("Block ravi").performClick()
        compose.onNodeWithTag("ConfirmButton").performClick()

        compose.waitUntilDoesNotExist(hasText("Buy my stuff"), 5_000)
        compose.onNodeWithText("Nice weather").assertExists()
    }

    @Test
    fun aMuteReplacesTheMessageBox() {
        startApp()
        openNearby()
        compose.waitFor(hasTestTag("ChatMessage"))
        server.push("memberMuted", buildJsonObject {
            put("channelId", DEFAULT_CHANNEL); put("userId", MY_ID); put("username", "asha")
            put("mutedUntil", System.currentTimeMillis() + 30 * 60_000); put("by", "vote")
        })
        compose.waitFor(hasTestTag("MutedNotice"))
        compose.waitUntilDoesNotExist(hasTestTag("ChatMessage"), 5_000)
        compose.waitFor(hasText("You were muted by votes", substring = true))
    }

    @Test
    fun theLoginScreenLinksTheTermsAndPrivacyPolicy() {
        startApp(signedIn = false)
        compose.waitFor(hasTestTag("LegalNotice"))
        compose.onNodeWithTag("LegalNotice").assertTextContains("Terms of use", substring = true)
        compose.onNodeWithTag("LegalNotice").assertTextContains("Privacy policy", substring = true)
    }

    @Test
    fun deletingTheAccountSignsOut() {
        startApp()
        compose.waitFor(hasTestTag("ListMenu"))
        compose.onNodeWithTag("ListMenu").performClick()
        compose.waitFor(hasTestTag("MenuDeleteAccount"))
        compose.onNodeWithTag("MenuDeleteAccount").performClick()
        compose.waitFor(hasTestTag("DeleteAccountConfirm"))
        compose.onNodeWithTag("DeleteAccountConfirm").performClick()

        compose.waitFor(hasTestTag("PhoneField")) // back at the login screen
        assertEquals(1, server.sent("deleteAccount").size)
    }

    @Test
    fun reportingAMessageSendsItAndBlocksTheSender() {
        startApp {
            history[DEFAULT_CHANNEL] = mutableListOf(message("m1", DEFAULT_CHANNEL, "ravi", "You are all idiots", 1000))
        }
        openNearby()
        compose.waitFor(hasText("You are all idiots"))
        compose.onNodeWithText("You are all idiots").performTouchInput { longClick() }
        compose.waitFor(hasTestTag("MessageReport"))
        compose.onNodeWithTag("MessageReport").performClick()
        compose.waitFor(hasTestTag("ReportReason-harassment"))
        compose.onNodeWithTag("ReportReason-harassment").performClick()
        compose.onNodeWithTag("ReportDetails").performTextInput("insults everyone")
        compose.onNodeWithTag("ReportSend").performClick()

        compose.waitUntil(10_000) { server.sent("report").isNotEmpty() }
        val report = server.sent("report").single()
        assertEquals("77", report["userId"]!!.jsonPrimitive.content)
        assertEquals("m1", report["messageId"]!!.jsonPrimitive.content)
        assertEquals("harassment", report["reason"]!!.jsonPrimitive.content)
        assertEquals("insults everyone", report["details"]!!.jsonPrimitive.content)
        compose.waitUntilDoesNotExist(hasText("You are all idiots"), 5_000) // "Also block" is ticked by default
    }

    @Test
    fun creatingAChannelOpensIt() {
        startApp()
        compose.waitFor(hasTestTag("NewChannelButton"))
        compose.onNodeWithTag("NewChannelButton").performClick()
        compose.waitFor(hasTestTag("ChannelNameField"))
        compose.onNodeWithTag("ChannelNameField").performTextInput("Chai club")
        compose.onNodeWithTag("CreateChannelButton").performClick()

        compose.waitFor(hasTestTag("ChatScreen"))
        compose.waitFor(hasText("Chai club"))
        assertTrue(server.sent("createChannel").single()["name"]!!.jsonPrimitive.content == "Chai club")
    }
}
