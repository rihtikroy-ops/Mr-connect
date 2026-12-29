package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.AudioRouteHelper
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseMarkdownLines
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.widget.MrConnectClockWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MrConnectRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `markdown parser produces headings bullets and paragraphs`() {
        val sample = """
            # Audit Summary
            ## Findings
            - **LAN Encryption** active via `MRC2`
            1. Check battery optimization
            Plain line here
        """.trimIndent()

        val blocks = parseMarkdownLines(sample)
        assertEquals(5, blocks.size)
        assertTrue(blocks[0] is MarkdownBlock.Heading && (blocks[0] as MarkdownBlock.Heading).level == 1)
        assertTrue(blocks[1] is MarkdownBlock.Heading && (blocks[1] as MarkdownBlock.Heading).level == 2)
        assertTrue(blocks[2] is MarkdownBlock.Bullet)
        assertTrue(blocks[3] is MarkdownBlock.Bullet)
        assertTrue(blocks[4] is MarkdownBlock.Paragraph)
    }

    @Test
    fun `audio route helper inspects safely without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val diag = AudioRouteHelper.inspect(context)
        assertTrue(diag.activeRouteLabel.isNotBlank())
    }

    @Test
    fun `app lock screen validates pin and displays error on mismatch`() {
        var unlocked = false
        composeRule.setContent {
            MyApplicationTheme {
                AppLockScreen(
                    onVerifyPin = { pin ->
                        if (pin == "4321") {
                            unlocked = true
                            null
                        } else {
                            "Incorrect PIN. Try again."
                        }
                    }
                )
            }
        }

        composeRule.onNodeWithTag("app_lock_pin_input").performTextInput("1111")
        composeRule.onNodeWithTag("app_lock_unlock_button").performClick()
        composeRule.onNodeWithText("Incorrect PIN. Try again.").assertIsDisplayed()
        assertTrue(!unlocked)

        composeRule.onNodeWithTag("app_lock_pin_input").performTextInput("4321")
        composeRule.onNodeWithTag("app_lock_unlock_button").performClick()
        assertTrue(unlocked)
    }

    @Test
    fun `guide screen renders search and black screen help`() {
        composeRule.setContent {
            MyApplicationTheme {
                GuideScreen(onBack = {}, onShowInfo = {})
            }
        }

        composeRule.onNodeWithTag("guide_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_back_button").assertIsDisplayed()
    }

    @Test
    fun `clock widget remote views inflate real time layout cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val views = MrConnectClockWidgetProvider.buildRemoteViews(context)
        assertEquals(R.layout.widget_mr_connect_clock, views.layoutId)
    }
}
