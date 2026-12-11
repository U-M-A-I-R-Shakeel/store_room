package com.umair.storeroom

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ItemListActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<ItemListActivity>()

    @Test
    fun `the screen lists the sample items from the database`() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Store room items (60)").fetchSemanticsNodes().isNotEmpty()
        }
        // Sorted by category, then name: Art comes first.
        compose.onNodeWithText("Poster paint 500 ml blue").assertIsDisplayed()
        compose.onNodeWithText("ART-002 · Art").assertIsDisplayed()
    }
}
