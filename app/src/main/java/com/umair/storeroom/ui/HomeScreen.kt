package com.umair.storeroom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.umair.storeroom.data.Item

/** Shown when no count is running: every item, and a button to start a count. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    items: List<Item>,
    startError: String?,
    snackbar: SnackbarHostState,
    onStart: (countedBy: String) -> Unit,
    onStartDialogClosed: () -> Unit,
    syncLabel: String = "Sync",
    conflicts: Int = 0,
    onOpenSync: () -> Unit = {},
    onOpenConflicts: () -> Unit = {},
    onOpenReport: () -> Unit = {},
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Store room items (${items.size})") },
                actions = { TextButton(onClick = onOpenSync) { Text(syncLabel) } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { asking = true }) { Text("Start count") }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { ConflictBanner(conflicts, onOpenConflicts) }
            item {
                OutlinedButton(
                    onClick = onOpenReport,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text("Count reports") }
            }
            items(items, key = { it.code }) { item ->
                ItemRow(item)
                HorizontalDivider()
            }
        }
    }
    if (asking) {
        StartCountDialog(
            error = startError,
            onStart = onStart,
            onDismiss = {
                asking = false
                onStartDialogClosed()
            },
        )
    }
}

@Composable
private fun StartCountDialog(error: String?, onStart: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start a stock count") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Your name") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onStart(name) }),
            )
        },
        confirmButton = { TextButton(onClick = { onStart(name) }) { Text("Start") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ItemRow(item: Item) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${item.code} · ${item.category}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("${item.expectedQuantity} ${item.unit}", style = MaterialTheme.typography.bodyMedium)
    }
}

@Preview(showBackground = true)
@Composable
private fun HomePreview() {
    MaterialTheme {
        HomeScreen(
            items = listOf(
                Item("ART-001", "Poster paint 500 ml red", "Art", "bottle", 9, 0),
                Item("STA-001", "A4 copy paper 80 gsm", "Stationery", "ream", 27, 0),
            ),
            startError = null,
            snackbar = SnackbarHostState(),
            onStart = {},
            onStartDialogClosed = {},
        )
    }
}
