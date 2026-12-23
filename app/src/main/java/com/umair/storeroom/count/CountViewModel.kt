package com.umair.storeroom.count

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.umair.storeroom.StoreRoomApp
import com.umair.storeroom.data.CountSession
import com.umair.storeroom.data.CountedItem
import com.umair.storeroom.data.Item
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StockCounts
import com.umair.storeroom.data.StoreRoomDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream

data class CountUiState(
    /** True until the database has said whether a count is open. */
    val loading: Boolean = true,
    val items: List<Item> = emptyList(),
    /** The open count session. Null means no count is running. */
    val session: CountSession? = null,
    val counted: List<CountedItem> = emptyList(),
    val selected: Item? = null,
    /** Set when [selected] was already counted in this session. */
    val previousCount: CountedItem? = null,
    val quantity: String = "",
    val itemError: String? = null,
    val quantityError: String? = null,
    val cameraBlocked: Boolean = false,
    val scannerOpen: Boolean = false,
    val scanMessage: String? = null,
    val startError: String? = null,
    val snackbar: String? = null,
)

/**
 * Runs a stock count.
 *
 * Nothing important lives only in memory: the session and every saved count
 * line are written to the database at once, so they are there again after
 * the app is killed. The chosen item and the typed quantity are kept in
 * [SavedStateHandle], so they also come back when Android kills the app in
 * the background.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CountViewModel(
    private val db: StoreRoomDatabase,
    private val saved: SavedStateHandle,
    openSampleItems: () -> InputStream,
    private val counts: StockCounts = StockCounts(db),
    /** Asks for the saved count to be sent to the server (see SyncScheduler). */
    private val requestSync: () -> Unit = {},
) : ViewModel() {

    private data class Feedback(
        val itemError: String? = null,
        val quantityError: String? = null,
        val cameraBlocked: Boolean = false,
        val scannerOpen: Boolean = false,
        val scanMessage: String? = null,
        val startError: String? = null,
        val snackbar: String? = null,
    )

    private val feedback = MutableStateFlow(Feedback())
    private val selectedCode = saved.getStateFlow<String?>(KEY_CODE, null)
    private val quantity = saved.getStateFlow(KEY_QUANTITY, "")

    private val session = db.counts().observeOpenSession()
    private val counted = session.flatMapLatest { s ->
        if (s == null) flowOf(emptyList()) else db.counts().observeCounted(s.id)
    }

    val state: StateFlow<CountUiState> =
        combine(
            combine(db.items().observeAll(), session, counted, ::Triple),
            selectedCode,
            quantity,
            feedback,
        ) { (items, session, counted), code, quantity, feedback ->
            CountUiState(
                loading = false,
                items = items,
                session = session,
                counted = counted,
                selected = items.firstOrNull { it.code == code },
                previousCount = counted.firstOrNull { it.code == code },
                quantity = quantity,
                itemError = feedback.itemError,
                quantityError = feedback.quantityError,
                cameraBlocked = feedback.cameraBlocked,
                scannerOpen = feedback.scannerOpen,
                scanMessage = feedback.scanMessage,
                startError = feedback.startError,
                snackbar = feedback.snackbar,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CountUiState())

    private var lastScan: String? = null
    private var lastScanAt = 0L

    init {
        viewModelScope.launch { SampleItems.loadIfEmpty(db, openSampleItems) }
    }

    fun startSession(countedBy: String) {
        if (countedBy.isBlank()) {
            feedback.update { it.copy(startError = Messages.NAME_EMPTY) }
            return
        }
        feedback.update { it.copy(startError = null) }
        clearDraft()
        viewModelScope.launch { counts.start(countedBy) }
    }

    fun clearStartError() = feedback.update { it.copy(startError = null) }

    fun selectItem(code: String) {
        saved[KEY_CODE] = code
        saved[KEY_QUANTITY] = ""
        feedback.update { it.copy(itemError = null, quantityError = null) }
    }

    fun onQuantityChange(text: String) {
        saved[KEY_QUANTITY] = text.take(8)
        feedback.update { it.copy(quantityError = null) }
    }

    /** Called for every barcode the camera reads while the scanner is open. */
    fun onScanned(raw: String?, nowMillis: Long = System.currentTimeMillis()) {
        if (!feedback.value.scannerOpen) return
        // The camera reads the same barcode many times a second. Handle it once.
        if (raw == lastScan && nowMillis - lastScanAt < SCAN_REPEAT_MS) return
        lastScan = raw
        lastScanAt = nowMillis

        when (val scan = CountInput.readScan(raw)) {
            CountInput.Scan.Unreadable ->
                feedback.update { it.copy(scanMessage = Messages.SCAN_UNREADABLE) }
            is CountInput.Scan.NotALabel ->
                feedback.update { it.copy(scanMessage = Messages.notALabel(scan.raw)) }
            is CountInput.Scan.Code -> viewModelScope.launch {
                if (db.items().get(scan.code) == null) {
                    feedback.update { it.copy(scanMessage = Messages.unknownCode(scan.code)) }
                } else {
                    selectItem(scan.code)
                    feedback.update { it.copy(scannerOpen = false, scanMessage = null) }
                }
            }
        }
    }

    fun openScanner() {
        lastScan = null
        feedback.update {
            it.copy(scannerOpen = true, scanMessage = null, itemError = null, cameraBlocked = false)
        }
    }

    fun closeScanner() = feedback.update { it.copy(scannerOpen = false, scanMessage = null) }

    fun onScannerFailed() =
        feedback.update { it.copy(scannerOpen = false, scanMessage = null, itemError = Messages.CAMERA_FAILED) }

    fun onNoCamera() = feedback.update { it.copy(itemError = Messages.NO_CAMERA) }

    fun onCameraDenied(permanently: Boolean) = feedback.update {
        it.copy(
            itemError = if (permanently) Messages.CAMERA_BLOCKED else Messages.CAMERA_DENIED,
            cameraBlocked = permanently,
        )
    }

    fun save() {
        val code = selectedCode.value
        if (code == null) {
            feedback.update { it.copy(itemError = Messages.NO_ITEM) }
            return
        }
        val result = CountInput.readQuantity(quantity.value)
        if (result !is CountInput.Quantity.Valid) {
            feedback.update { it.copy(quantityError = Messages.quantityError(result)) }
            return
        }
        viewModelScope.launch {
            try {
                val session = db.counts().openSession() ?: return@launch
                counts.record(session.id, code, result.value)
                requestSync()
                val item = db.items().get(code)
                clearDraft()
                feedback.update {
                    it.copy(snackbar = item?.let { i -> Messages.saved(result.value, i.unit, i.name) })
                }
            } catch (e: Exception) {
                feedback.update { it.copy(quantityError = Messages.SAVE_FAILED) }
            }
        }
    }

    fun finish() {
        viewModelScope.launch {
            val session = db.counts().openSession() ?: return@launch
            val countedSoFar = db.counts().observeCounted(session.id).first().size
            counts.finish(session.id)
            val differ = counts.differences(session.id).size
            clearDraft()
            feedback.update { Feedback(snackbar = Messages.finished(countedSoFar, differ)) }
        }
    }

    fun snackbarShown() = feedback.update { it.copy(snackbar = null) }

    private fun clearDraft() {
        saved[KEY_CODE] = null
        saved[KEY_QUANTITY] = ""
        feedback.update { it.copy(itemError = null, quantityError = null) }
    }

    companion object {
        private const val KEY_CODE = "selected_code"
        private const val KEY_QUANTITY = "quantity"
        private const val SCAN_REPEAT_MS = 2_000L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as StoreRoomApp
                CountViewModel(
                    db = app.database,
                    saved = createSavedStateHandle(),
                    openSampleItems = { app.assets.open(SampleItems.ASSET) },
                    requestSync = app.syncScheduler::requestSync,
                )
            }
        }
    }
}
