package com.umair.storeroom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.umair.storeroom.count.CountViewModel
import com.umair.storeroom.report.ReportShare
import com.umair.storeroom.report.ReportViewModel
import com.umair.storeroom.sync.SyncViewModel
import com.umair.storeroom.ui.ReportScreen
import kotlinx.coroutines.launch
import com.umair.storeroom.ui.ConflictScreen
import com.umair.storeroom.ui.CountScreen
import com.umair.storeroom.ui.SyncScreen
import com.umair.storeroom.ui.syncLabel
import com.umair.storeroom.ui.HomeScreen

/**
 * The app's only activity. While a count is open in the database it shows
 * the count screen, so reopening the app after it was killed goes straight
 * back to the count in progress.
 */
class MainActivity : ComponentActivity() {
    private val vm: CountViewModel by viewModels { CountViewModel.Factory }
    private val syncVm: SyncViewModel by viewModels { SyncViewModel.Factory }
    private val reportVm: ReportViewModel by viewModels { ReportViewModel.Factory }

    private enum class Screen { MAIN, SYNC, CONFLICTS, REPORT }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    val state by vm.state.collectAsStateWithLifecycle()
                    val sync by syncVm.state.collectAsStateWithLifecycle()
                    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
                    val snackbar = remember { SnackbarHostState() }
                    val label = syncLabel(sync.online, sync.counts, sync.syncEnabled)
                    val scope = rememberCoroutineScope()
                    var sharing by remember { mutableStateOf(false) }
                    // Tells Android when the real screen (not "Loading…") is up, so
                    // startup can be measured to that point ("Fully drawn" in logcat).
                    ReportDrawnWhen { !state.loading }
                    LaunchedEffect(state.snackbar) {
                        state.snackbar?.let {
                            vm.snackbarShown()
                            snackbar.showSnackbar(it)
                        }
                    }
                    when {
                        state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Text("Loading…")
                        }
                        screen == Screen.SYNC -> SyncScreen(
                            state = sync,
                            onBack = { screen = Screen.MAIN },
                            onSyncNow = syncVm::syncNow,
                            onOpenConflicts = { screen = Screen.CONFLICTS },
                        )
                        screen == Screen.REPORT -> {
                            val report by reportVm.state.collectAsStateWithLifecycle()
                            ReportScreen(
                                state = report,
                                onBack = { screen = Screen.MAIN },
                                onChooseSession = reportVm::chooseSession,
                                onFilter = reportVm::setFilter,
                                sharing = sharing,
                                onShare = {
                                    val current = report.report ?: return@ReportScreen
                                    sharing = true
                                    scope.launch {
                                        try {
                                            val file = ReportShare.writeFile(this@MainActivity, current)
                                            startActivity(ReportShare.shareIntent(this@MainActivity, file))
                                        } catch (e: Exception) {
                                            snackbar.showSnackbar("The report couldn't be exported. Try again.")
                                        } finally {
                                            sharing = false
                                        }
                                    }
                                },
                            )
                        }
                        screen == Screen.CONFLICTS -> ConflictScreen(
                            conflicts = sync.conflicts,
                            onBack = { screen = Screen.MAIN },
                            onChoose = syncVm::choose,
                        )
                        state.session == null -> HomeScreen(
                            items = state.items,
                            startError = state.startError,
                            snackbar = snackbar,
                            onStart = vm::startSession,
                            onStartDialogClosed = vm::clearStartError,
                            syncLabel = label,
                            conflicts = sync.counts.conflicts,
                            onOpenSync = { screen = Screen.SYNC },
                            onOpenConflicts = { screen = Screen.CONFLICTS },
                            onOpenReport = { screen = Screen.REPORT },
                        )
                        else -> CountScreen(
                            state = state,
                            vm = vm,
                            snackbar = snackbar,
                            syncLabel = label,
                            syncEnabled = sync.syncEnabled,
                            conflicts = sync.counts.conflicts,
                            onOpenSync = { screen = Screen.SYNC },
                            onOpenConflicts = { screen = Screen.CONFLICTS },
                            onOpenReport = { screen = Screen.REPORT },
                        )
                    }
                }
            }
        }
    }
}
