package com.umair.storeroom.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.umair.storeroom.data.SessionInfo
import com.umair.storeroom.report.LineStatus
import com.umair.storeroom.report.Report
import com.umair.storeroom.report.ReportLine
import com.umair.storeroom.report.ReportUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val REPORT_LIST_TAG = "report-list"

private val dayFormat = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())

fun sessionTitle(session: SessionInfo): String =
    "${dayFormat.format(Date(session.startedAt))} · ${session.countedBy}" +
        if (session.finishedAt == null) " · in progress" else ""

/** "−2" for short, "+3" for over, "0" for a match, "—" when not counted. */
fun differenceText(line: ReportLine): String = when (val d = line.difference) {
    null -> "—"
    0 -> "0"
    else -> if (d > 0) "+$d" else "−${-d}"
}

/**
 * The count report for the head of admin: a short summary, then every item
 * with expected, counted and difference.
 *
 * Built for cheap phones and long lists: one lazy list with simple,
 * fixed-layout rows (only the rows on screen are drawn), column headings that
 * stay at the top while scrolling, and filters so the problems can be shown
 * on their own. Sorting is done off the main thread in the view model.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReportScreen(
    state: ReportUiState,
    onBack: () -> Unit,
    onChooseSession: (String) -> Unit,
    onFilter: (LineStatus?) -> Unit,
    onShare: () -> Unit,
    sharing: Boolean = false,
) {
    BackHandler(onBack = onBack)
    val report = state.report
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Count report") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    if (report != null) {
                        TextButton(onClick = onShare, enabled = !sharing) {
                            Text(if (sharing) "Preparing…" else "Share CSV")
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            report == null -> Text(
                "No counts yet. Start a count, then come back for its report.",
                Modifier.padding(padding).padding(16.dp),
            )
            else -> {
                val shown = report.lines(state.filter)
                val listState = rememberLazyListState()
                // A new filter or session starts at the top.
                LaunchedEffect(state.filter, report.session.id) { listState.scrollToItem(0) }
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding).testTag(REPORT_LIST_TAG),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item(key = "session", contentType = "session") {
                        SessionPicker(state.sessions, report.session, onChooseSession)
                    }
                    item(key = "summary", contentType = "summary") { SummaryCard(report) }
                    item(key = "filters", contentType = "filters") { Filters(report, state.filter, onFilter) }
                    stickyHeader(key = "headings", contentType = "headings") { ColumnHeadings() }
                    if (shown.isEmpty()) {
                        item(key = "empty", contentType = "empty") {
                            Text("No items here.", Modifier.padding(16.dp))
                        }
                    }
                    items(shown, key = { it.code }, contentType = { "line" }) { line ->
                        LineRow(line)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionPicker(sessions: List<SessionInfo>, current: SessionInfo, onChoose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        TextButton(onClick = { open = true }, enabled = sessions.size > 1) {
            Text(
                "Count of " + sessionTitle(current) + if (sessions.size > 1) "  ▾" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sessions.forEach { session ->
                DropdownMenuItem(
                    text = { Text("${sessionTitle(session)} (${session.lines} counted)") },
                    onClick = {
                        open = false
                        onChoose(session.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(report: Report) {
    val s = report.summary
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Counted ${s.counted} of ${s.items} items", style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    s.counted == 0 -> "Nothing has been counted yet."
                    s.short == 0 && s.over == 0 -> "Every counted item matches what was expected."
                    else -> "${s.short} short, ${s.over} over, ${s.match} matching" +
                        if (s.notCounted > 0) ", ${s.notCounted} not counted." else "."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (s.worstShort.isNotEmpty()) {
                Text(
                    "Most short: " + s.worstShort.joinToString("; ") {
                        "${it.name} ${differenceText(it)} ${it.unit}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun Filters(report: Report, current: LineStatus?, onFilter: (LineStatus?) -> Unit) {
    val s = report.summary
    val options = listOf(
        null to "All ${s.items}",
        LineStatus.SHORT to "Short ${s.short}",
        LineStatus.OVER to "Over ${s.over}",
        LineStatus.NOT_COUNTED to "Not counted ${s.notCounted}",
        LineStatus.MATCH to "Matching ${s.match}",
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options, key = { it.second.substringBefore(' ') }) { (status, label) ->
            FilterChip(selected = current == status, onClick = { onFilter(status) }, label = { Text(label) })
        }
    }
}

/** Fits 5-digit numbers; leaves the item name about 120 dp on a 320 dp phone. */
private val NUMBER_WIDTH = 56.dp

@Composable
private fun ColumnHeadings() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.labelMedium
        Text("Item", Modifier.weight(1f), style = style)
        Text("Expected", Modifier.width(NUMBER_WIDTH), style = style, textAlign = TextAlign.End, maxLines = 1)
        Text("Counted", Modifier.width(NUMBER_WIDTH), style = style, textAlign = TextAlign.End, maxLines = 1)
        Text("Diff", Modifier.width(NUMBER_WIDTH), style = style, textAlign = TextAlign.End, maxLines = 1)
    }
}

@Composable
private fun LineRow(line: ReportLine) {
    val (statusText, color) = when (line.status) {
        LineStatus.SHORT -> "short" to MaterialTheme.colorScheme.error
        LineStatus.OVER -> "over" to Color(0xFF8A5300) // dark amber: readable in sunlight
        LineStatus.MATCH -> "matches" to MaterialTheme.colorScheme.onSurfaceVariant
        LineStatus.NOT_COUNTED -> "not counted" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            // TalkBack reads the whole row as one sentence.
            .semantics(mergeDescendants = true) {
                contentDescription = "${line.name}, expected ${line.expected}, " +
                    (line.counted?.let { "counted $it, $statusText" } ?: "not counted") + ", ${line.unit}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                line.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${line.code} · ${line.unit}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(line.expected.toString(), Modifier.width(NUMBER_WIDTH), textAlign = TextAlign.End)
        Text(line.counted?.toString() ?: "—", Modifier.width(NUMBER_WIDTH), textAlign = TextAlign.End)
        // The word under the number says it without relying on colour.
        Column(Modifier.width(NUMBER_WIDTH), horizontalAlignment = Alignment.End) {
            Text(
                differenceText(line),
                color = color,
                fontWeight = if (line.status == LineStatus.SHORT || line.status == LineStatus.OVER) FontWeight.Bold else null,
            )
            Text(statusText, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        }
    }
}
