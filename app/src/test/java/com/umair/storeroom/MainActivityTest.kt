package com.umair.storeroom

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.umair.storeroom.count.Messages
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    /** WorkManager must exist before the activity starts; sync never runs in these tests. */
    @get:Rule(order = 0)
    val workManager = object : TestWatcher() {
        override fun starting(description: Description) =
            WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String, substring: Boolean = false) {
        try {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError(
                "\"$text\" never appeared. Screen:\n" + compose.onAllNodes(isRoot()).printToString(maxDepth = Int.MAX_VALUE),
                e,
            )
        }
    }

    /** The saved lines sit below the entry card, off the small test screen. */
    private fun showSavedLine(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun SemanticsNodeInteractionsProvider.field(label: String) =
        onNode(hasSetTextAction() and hasText(label))

    @Test
    fun `the home screen lists the sample items`() {
        waitFor("Store room items (60)")
        // Sorted by category, then name: Art comes first.
        compose.onNodeWithText("Poster paint 500 ml blue").assertIsDisplayed()
        compose.onNodeWithText("ART-002 · Art").assertIsDisplayed()
    }

    @Test
    fun `a keeper starts a count, fixes mistakes and saves a line that survives recreation`() {
        waitFor("Store room items (60)")
        compose.onNodeWithText("Start count").performClick()
        compose.onNodeWithText("Start").performClick()
        waitFor(Messages.NAME_EMPTY)
        compose.field("Your name").performTextInput("Mrs Khan")
        compose.onNodeWithText("Start").performClick()
        waitFor("Mrs Khan · 0 of 60 counted")

        // Save before choosing anything.
        compose.onNodeWithText("Save count").performClick()
        waitFor(Messages.NO_ITEM)

        // This test device has no camera, so scanning explains the way round it.
        compose.onNodeWithText("Scan barcode").performClick()
        waitFor(Messages.NO_CAMERA)

        // Pick the item by searching.
        compose.onNodeWithText("Pick item").performClick()
        compose.field("Search by name or code").performTextInput("copy paper")
        compose.onNodeWithText("A4 copy paper 80 gsm").performClick()
        waitFor("STA-001 · Stationery")

        // Empty, then wrong, then right.
        compose.onNodeWithText("Save count").performClick()
        waitFor(Messages.QUANTITY_EMPTY)
        compose.field("Counted quantity").performTextInput("2.5")
        compose.onNodeWithText("Save count").performClick()
        waitFor(Messages.QUANTITY_NOT_WHOLE)

        compose.activityRule.scenario.recreate()
        waitFor("Mrs Khan · 0 of 60 counted")
        // The chosen item and the typed text survived recreation.
        waitFor("STA-001 · Stationery")
        waitFor("2.5")
    }

    @Test
    fun `a saved count stays after the activity is recreated`() {
        waitFor("Store room items (60)")
        compose.onNodeWithText("Start count").performClick()
        compose.field("Your name").performTextInput("Mr Ali")
        compose.onNodeWithText("Start").performClick()
        waitFor("Mr Ali · 0 of 60 counted")

        compose.onNodeWithText("Pick item").performClick()
        compose.field("Search by name or code").performTextInput("SPO-003")
        compose.onNodeWithText("Cricket bat").performClick()
        compose.field("Counted quantity").performTextInput("7")
        compose.onNodeWithText("Save count").performClick()
        waitFor("Mr Ali · 1 of 60 counted")
        showSavedLine("7 pcs")

        compose.activityRule.scenario.recreate()
        waitFor("Mr Ali · 1 of 60 counted")
        showSavedLine("7 pcs")
        compose.onNodeWithText("Cricket bat").assertIsDisplayed()
    }
}
