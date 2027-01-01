package com.umair.storeroom.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.umair.storeroom.data.SyncConflict
import com.umair.storeroom.data.SyncCounts
import com.umair.storeroom.data.SyncLogEntry
import com.umair.storeroom.data.SyncOutcome
import com.umair.storeroom.data.SyncStatus
import com.umair.storeroom.data.Winner
import com.umair.storeroom.sync.SyncUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Short sync status for the top bar of the home and count screens. */
fun syncLabel(online: Boolean, counts: SyncCounts, enabled: Boolean = true): String = when {
    !enabled -> "Sync off"
    counts.conflicts > 0 -> "Sync · ${counts.conflicts} to check"
    counts.pending > 0 && !online -> "Offline · ${counts.pending} waiting"
    counts.pending > 0 -> "Sync · ${counts.pending} waiting"
    !online -> "Offline"
    else -> "Sync"
}

fun syncStatusText(status: SyncStatus?, syncEnabled: Boolean = true): String = when {
    !syncEnabled -> "Saved on this phone"
    else -> syncStatusText(status)
}

fun syncStatusText(status: SyncStatus?): String = when (status) {
    SyncStatus.PENDING -> "Waiting to sync"
    SyncStatus.CONFLICT -> "Needs a decision"
    SyncStatus.SYNCED -> "Synced"
    SyncStatus.FAILED -> "Not accepted"
    null -> ""
}

/** Shown on the main screens while any conflict waits for the store keeper. */
@Composable
fun ConflictBanner(conflicts: Int, onOpen: () -> Unit) {
    if (conflicts == 0) return
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "${conflicts} count${if (conflicts == 1) " needs" else "s need"} a decision: " +
                    "the server expects a different quantity.",
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text("Review", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(state: SyncUiState, onBack: () -> Unit, onSyncNow: () -> Unit, onOpenConflicts: () -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sync") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!state.syncEnabled) {
                            Text("Sync is off in this version", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "No server is set up, so counts are kept on this phone. " +
                                    "To send them, open Count reports and tap Share CSV.",
                            )
                        } else {
                            Text(
                                if (state.online) "Online" else "Offline: counts are kept and sent when the network is back.",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Text("Waiting to sync: ${state.counts.pending}")
                        Text("Need a decision: ${state.counts.conflicts}")
                        Text("Synced: ${state.counts.synced}")
                        if (state.counts.failed > 0) Text("Not accepted by the server: ${state.counts.failed}")
                        if (state.syncEnabled) {
                            Text(
                                "Server: ${state.serverUrl}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (state.syncEnabled) {
                                Button(onClick = onSyncNow, enabled = !state.running) {
                                    Text(if (state.running) "Syncing…" else "Sync now")
                                }
                            }
                            if (state.counts.conflicts > 0) {
                                OutlinedButton(onClick = onOpenConflicts) { Text("Review conflicts") }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    if (state.log.isEmpty()) "No sync attempts yet." else "Sync log (newest first)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(state.log, key = { it.id }) { entry ->
                LogRow(entry)
                HorizontalDivider()
            }
        }
    }
}

private val timeFormat = SimpleDateFormat("d MMM HH:mm:ss", Locale.getDefault())

@Composable
private fun LogRow(entry: SyncLogEntry) {
    val (label, isProblem) = when (entry.outcome) {
        SyncOutcome.SYNCED -> "Synced" to false
        SyncOutcome.RESOLVED -> "Settled" to false
        SyncOutcome.CONFLICT -> "Conflict" to true
        SyncOutcome.NETWORK_ERROR -> "No connection" to true
        SyncOutcome.SERVER_ERROR -> "Server error" to true
        SyncOutcome.REJECTED -> "Refused" to true
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                label,
                fontWeight = FontWeight.Bold,
                color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Text(entry.itemCode)
            Text(
                timeFormat.format(Date(entry.at)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Text(entry.message, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Lists every count whose expected quantity differs between the phone and the
 * server, and lets the store keeper choose which number wins.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConflictScreen(conflicts: List<SyncConflict>, onBack: () -> Unit, onChoose: (SyncConflict, Winner) -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Check quantities") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text(
                    if (conflicts.isEmpty()) {
                        "Nothing to check. Every count agrees with the server."
                    } else {
                        "The server expects a different quantity for these items than this phone did. " +
                            "Choose which number is right. Your counts themselves are not changed."
                    },
                    Modifier.padding(16.dp),
                )
            }
            items(conflicts, key = { "${it.sessionId}:${it.itemCode}" }) { conflict ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(conflict.name, style = MaterialTheme.typography.titleMedium)
                        Text(conflict.itemCode, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("You counted: ${conflict.countedQuantity} ${conflict.unit}")
                        Text("This phone expected: ${conflict.phoneExpected} ${conflict.unit}")
                        Text("The server expects: ${conflict.serverExpected} ${conflict.unit}")
                        Button(
                            onClick = { onChoose(conflict, Winner.PHONE) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Keep phone's ${conflict.phoneExpected}") }
                        OutlinedButton(
                            onClick = { onChoose(conflict, Winner.SERVER) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Use server's ${conflict.serverExpected}") }
                    }
                }
            }
        }
    }
}
