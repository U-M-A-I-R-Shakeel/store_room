package com.umair.storeroom.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.umair.storeroom.data.ReportRow
import com.umair.storeroom.data.SessionInfo
import com.umair.storeroom.report.LineStatus
import com.umair.storeroom.report.Report
import com.umair.storeroom.report.ReportUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A cheap phone: 320 x 569 dp at 240 dpi (480 x 854 pixels), with 2,000 items. */
@Config(qualifiers = "w320dp-h569dp-hdpi")
@RunWith(RobolectricTestRunner::class)
class ReportScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val session = SessionInfo("s1", 0, null, "Mrs Khan", 1500)

    private val rows = (1..2000).map { n ->
        val expected = n % 50
        val counted = when {
            n > 1500 -> null
            n % 10 == 0 -> expected - 3 // short
            n % 25 == 0 -> expected + 2 // over
            else -> expected
        }
        ReportRow("LNG-%04d".format(n), "Long list item number $n with a fairly long name", "Cat ${n % 9}", "pcs", expected, counted)
    }

    private fun show(): (LineStatus?) -> Unit {
        var state by mutableStateOf(ReportUiState(loading = false, sessions = listOf(session), report = Report(session, rows)))
        compose.setContent {
            MaterialTheme {
                ReportScreen(state, onBack = {}, onChooseSession = {}, onFilter = { state = state.copy(filter = it) }, onShare = {})
            }
        }
        return { state = state.copy(filter = it) }
    }

    @Test
    fun `the summary and headings are on screen first`() {
        show()
        compose.onNodeWithText("Counted 1500 of 2000 items").assertIsDisplayed()
        compose.onNodeWithText("Expected").assertIsDisplayed()
        compose.onNodeWithText("Share CSV").assertIsDisplayed()
        val summary = Report(session, rows).summary
        compose.onNodeWithText(
            "${summary.short} short, ${summary.over} over, ${summary.match} matching, ${summary.notCounted} not counted.",
        ).assertIsDisplayed()
    }

    @Test
    fun `the end of a 2000 item list can be reached and only visible rows are drawn`() {
        show()
        val last = Report(session, rows).lines.last()
        compose.onNodeWithTag(REPORT_LIST_TAG).performScrollToNode(hasText(last.name))
        compose.onNodeWithText(last.name).assertIsDisplayed()
        // The column headings stay at the top while scrolling.
        compose.onNodeWithText("Expected").assertIsDisplayed()
        val drawn = compose.onAllNodesWithText("Long list item number", substring = true).fetchSemanticsNodes().size
        assertTrue("only about a screenful of rows is composed, not 2000 ($drawn)", drawn < 40)
    }

    @Test
    fun `the short filter shows only short items`() {
        show()
        compose.onNodeWithText("Short ${Report(session, rows).summary.short}").performClick()
        compose.waitForIdle()
        val visible = compose.onAllNodesWithText("short").fetchSemanticsNodes().size
        val others = compose.onAllNodesWithText("matches").fetchSemanticsNodes().size +
            compose.onAllNodesWithText("not counted").fetchSemanticsNodes().size
        assertTrue(visible > 0)
        assertEquals(0, others)
    }
}
