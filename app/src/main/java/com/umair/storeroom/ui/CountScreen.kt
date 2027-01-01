package com.umair.storeroom.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.umair.storeroom.count.CountUiState
import com.umair.storeroom.count.CountViewModel

/** Shown while a count is open: choose an item, type how many, save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountScreen(
    state: CountUiState,
    vm: CountViewModel,
    snackbar: SnackbarHostState,
    syncLabel: String = "Sync",
    /** False in a build without a sync server: lines say they are saved, not waiting. */
    syncEnabled: Boolean = true,
    conflicts: Int = 0,
    onOpenSync: () -> Unit = {},
    onOpenConflicts: () -> Unit = {},
    onOpenReport: () -> Unit = {},
) {
    val session = state.session ?: return
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    val scan = rememberCameraScan(
        onGranted = vm::openScanner,
        onDenied = vm::onCameraDenied,
        onNoCamera = vm::onNoCamera,
    )
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Stock count")
                        Text(
                            "${session.countedBy} · ${state.counted.size} of ${state.items.size} counted",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenSync) { Text(syncLabel) }
                    TextButton(onClick = { confirmFinish = true }) { Text("Finish") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item { ConflictBanner(conflicts, onOpenConflicts) }
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val selected = state.selected
                        if (selected == null) {
                            Text("No item chosen", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Scan the barcode on the shelf label, or pick the item from the list.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Text(selected.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${selected.code} · ${selected.category}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            state.previousCount?.let {
                                Text(
                                    "Already counted: ${it.counted} ${it.unit}. Saving replaces it.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                        state.itemError?.let { ErrorMessage(it) }
                        if (state.cameraBlocked) {
                            TextButton(onClick = { context.openAppSettings() }) { Text("Open settings") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = scan, modifier = Modifier.weight(1f)) { Text("Scan barcode") }
                            OutlinedButton(onClick = { picking = true }, modifier = Modifier.weight(1f)) {
                                Text("Pick item")
                            }
                        }
                        OutlinedTextField(
                            value = state.quantity,
                            onValueChange = vm::onQuantityChange,
                            label = { Text("Counted quantity") },
                            suffix = selected?.let { { Text(it.unit) } },
                            singleLine = true,
                            isError = state.quantityError != null,
                            supportingText = state.quantityError?.let { { ErrorMessage(it) } },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { vm.save() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = vm::save, modifier = Modifier.fillMaxWidth()) { Text("Save count") }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text(
                        if (state.counted.isEmpty()) "Nothing counted yet." else "Counted so far",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenReport) { Text("Report so far") }
                }
            }
            items(state.counted, key = { it.code }) { line ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.selectItem(line.code) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(line.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            listOf(line.code, syncStatusText(line.syncStatus, syncEnabled)).filter { it.isNotEmpty() }
                                .joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("${line.counted} ${line.unit}", style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
            }
        }
    }

    if (picking) {
        ItemPickerDialog(
            items = state.items,
            countedCodes = state.counted.mapTo(HashSet()) { it.code },
            onPick = {
                vm.selectItem(it.code)
                picking = false
            },
            onClose = { picking = false },
        )
    }
    if (state.scannerOpen) {
        ScannerOverlay(
            message = state.scanMessage,
            onBarcode = { vm.onScanned(it) },
            onCameraFailed = vm::onScannerFailed,
            onClose = vm::closeScanner,
        )
    }
    if (confirmFinish) {
        val left = state.items.size - state.counted.size
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish this count?") },
            text = {
                Text(
                    "You counted ${state.counted.size} of ${state.items.size} items." +
                        (if (left > 0) " $left item${if (left == 1) " is" else "s are"} not counted." else "") +
                        " A finished count can't be changed.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    vm.finish()
                }) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep counting") } },
        )
    }
}

@Composable
private fun ErrorMessage(text: String) {
    // A live region makes TalkBack read the message out as soon as it appears.
    Text(
        text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * The camera permission flow. Returns what the Scan button does:
 * open the scanner if allowed, otherwise ask, and report a refusal
 * (and whether Android will no longer ask) so the screen can explain it.
 */
@Composable
private fun rememberCameraScan(
    onGranted: () -> Unit,
    onDenied: (permanently: Boolean) -> Unit,
    onNoCamera: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val activity = context.findActivity()
    var explain by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            onGranted()
        } else {
            // After a refusal Android only stops offering the rationale when the
            // keeper chose "don't ask again": then only Settings can turn it on.
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
            onDenied(!canAskAgain)
        }
    }
    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Allow the camera?") },
            text = { Text("The camera is only used to read the barcodes on shelf labels. No photos are saved.") },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    launcher.launch(Manifest.permission.CAMERA)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = {
                    explain = false
                    onDenied(false)
                }) { Text("Not now") }
            },
        )
    }
    return {
        when {
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> onNoCamera()
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED -> onGranted()
            activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA) ->
                explain = true
            else -> launcher.launch(Manifest.permission.CAMERA)
        }
    }
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
