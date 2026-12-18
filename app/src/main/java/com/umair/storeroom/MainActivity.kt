package com.umair.storeroom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.umair.storeroom.count.CountViewModel
import com.umair.storeroom.ui.CountScreen
import com.umair.storeroom.ui.HomeScreen

/**
 * The app's only activity. While a count is open in the database it shows
 * the count screen, so reopening the app after it was killed goes straight
 * back to the count in progress.
 */
class MainActivity : ComponentActivity() {
    private val vm: CountViewModel by viewModels { CountViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    val state by vm.state.collectAsStateWithLifecycle()
                    val snackbar = remember { SnackbarHostState() }
                    LaunchedEffect(state.snackbar) {
                        state.snackbar?.let {
                            vm.snackbarShown()
                            snackbar.showSnackbar(it)
                        }
                    }
                    when {
                        state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        state.session == null -> HomeScreen(
                            items = state.items,
                            startError = state.startError,
                            snackbar = snackbar,
                            onStart = vm::startSession,
                            onStartDialogClosed = vm::clearStartError,
                        )
                        else -> CountScreen(state, vm, snackbar)
                    }
                }
            }
        }
    }
}
