package com.umair.storeroom.report

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.umair.storeroom.StoreRoomApp
import com.umair.storeroom.data.SessionInfo
import com.umair.storeroom.data.StoreRoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ReportUiState(
    val loading: Boolean = true,
    val sessions: List<SessionInfo> = emptyList(),
    /** Null when there has never been a count. */
    val report: Report? = null,
    /** Null shows every item. */
    val filter: LineStatus? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModel(db: StoreRoomDatabase, private val saved: SavedStateHandle) : ViewModel() {
    private val chosenId = saved.getStateFlow<String?>(KEY_SESSION, null)
    private val filter = saved.getStateFlow<String?>(KEY_FILTER, null)
    private val sessions = db.reports().observeSessions()

    /** The chosen session, or the newest one. */
    private val report = combine(sessions, chosenId) { all, id -> all.firstOrNull { it.id == id } ?: all.firstOrNull() }
        .flatMapLatest { session ->
            if (session == null) flowOf(null)
            else db.reports().observeRows(session.id).map { Report(session, it) }
        }
        // Sorting and grouping a long list is kept off the main thread.
        .flowOn(Dispatchers.Default)

    val state: StateFlow<ReportUiState> = combine(sessions, report, filter) { sessions, report, filter ->
        ReportUiState(
            loading = false,
            sessions = sessions,
            report = report,
            filter = filter?.let { LineStatus.valueOf(it) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportUiState())

    fun chooseSession(id: String) {
        saved[KEY_SESSION] = id
    }

    fun setFilter(status: LineStatus?) {
        saved[KEY_FILTER] = status?.name
    }

    companion object {
        private const val KEY_SESSION = "report_session"
        private const val KEY_FILTER = "report_filter"

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as StoreRoomApp
                ReportViewModel(app.database, createSavedStateHandle())
            }
        }
    }
}
