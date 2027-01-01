package com.umair.storeroom.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.umair.storeroom.BuildConfig
import com.umair.storeroom.StoreRoomApp
import com.umair.storeroom.data.StoreRoomDatabase
import com.umair.storeroom.data.SyncConflict
import com.umair.storeroom.data.SyncCounts
import com.umair.storeroom.data.SyncLogEntry
import com.umair.storeroom.data.Winner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncUiState(
    val online: Boolean = true,
    val running: Boolean = false,
    val counts: SyncCounts = SyncCounts(0, 0, 0, 0),
    val conflicts: List<SyncConflict> = emptyList(),
    val log: List<SyncLogEntry> = emptyList(),
    val serverUrl: String = "",
) {
    /** False when this build has no sync server. */
    val syncEnabled: Boolean get() = serverUrl.isNotBlank()
}

class SyncViewModel(
    db: StoreRoomDatabase,
    private val engine: SyncEngine,
    private val requestSync: () -> Unit,
    private val syncNowAction: () -> Unit,
    online: Flow<Boolean>,
    running: Flow<Boolean>,
    serverUrl: String,
) : ViewModel() {

    val state: StateFlow<SyncUiState> = combine(
        online,
        running,
        db.sync().observeCounts(),
        db.sync().observeConflicts(),
        db.sync().observeLog(),
    ) { online, running, counts, conflicts, log ->
        SyncUiState(online, running, counts, conflicts, log, serverUrl)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncUiState(serverUrl = serverUrl))

    init {
        // Send anything left in the queue from before the app was closed.
        requestSync()
    }

    fun syncNow() = syncNowAction()

    /** The store keeper's choice for one conflict. It is queued, then sent. */
    fun choose(conflict: SyncConflict, winner: Winner) {
        viewModelScope.launch {
            engine.choose(conflict.sessionId, conflict.itemCode, winner)
            requestSync()
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as StoreRoomApp
                SyncViewModel(
                    db = app.database,
                    engine = app.syncEngine,
                    requestSync = app.syncScheduler::requestSync,
                    syncNowAction = app.syncScheduler::syncNow,
                    online = app.network.observe(),
                    running = app.syncScheduler.observeRunning(),
                    serverUrl = BuildConfig.SYNC_BASE_URL,
                )
            }
        }
    }
}
