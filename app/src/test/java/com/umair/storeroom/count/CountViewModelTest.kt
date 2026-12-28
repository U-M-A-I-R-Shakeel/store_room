package com.umair.storeroom.count

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StoreRoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CountViewModelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val stores = mutableListOf<ViewModelStore>()
    private val jobs = mutableListOf<Job>()
    private val databases = mutableListOf<StoreRoomDatabase>()
    private lateinit var db: StoreRoomDatabase
    private lateinit var vm: CountViewModel

    @Before
    fun setUp() {
        // Robolectric's main thread is the test thread; run the view model elsewhere
        // so the test can block while it waits for the database.
        Dispatchers.setMain(Dispatchers.Default)
        db = Room.inMemoryDatabaseBuilder(context, StoreRoomDatabase::class.java).build().also { databases += it }
        vm = newViewModel(db)
    }

    @After
    fun tearDown() {
        stores.forEach { it.clear() }
        // Clearing only starts cancelling the view models' coroutines on another
        // thread. Wait for them, or one may still touch Dispatchers.Main (or the
        // database) while it is being reset.
        runBlocking { withTimeout(5_000) { jobs.joinAll() } }
        databases.forEach { it.close() }
        Dispatchers.resetMain()
    }

    private fun newViewModel(db: StoreRoomDatabase, saved: SavedStateHandle = SavedStateHandle()): CountViewModel {
        val store = ViewModelStore().also { stores += it }
        val factory = viewModelFactory {
            initializer { CountViewModel(db, saved, { context.assets.open(SampleItems.ASSET) }) }
        }
        return ViewModelProvider(store, factory)[CountViewModel::class.java]
            .also { jobs += it.viewModelScope.coroutineContext.job }
    }

    private fun CountViewModel.awaitState(test: (CountUiState) -> Boolean): CountUiState =
        runBlocking { withTimeout(5_000) { state.first { !it.loading && test(it) } } }

    private fun startCount(by: String = "Mrs Khan") {
        vm.awaitState { it.items.size == 60 }
        vm.startSession(by)
        vm.awaitState { it.session != null }
    }

    private fun lines() = runBlocking {
        val session = db.counts().openSession() ?: return@runBlocking emptyList()
        db.counts().observeCounted(session.id).first()
    }

    @Test
    fun `on first start the sample items load and no count is open`() {
        val state = vm.awaitState { it.items.size == 60 }
        assertNull(state.session)
    }

    @Test
    fun `a count needs a name`() {
        vm.awaitState { it.items.size == 60 }
        vm.startSession("  ")
        assertEquals(Messages.NAME_EMPTY, vm.awaitState { it.startError != null }.startError)
        vm.startSession("Mr Ali")
        assertEquals("Mr Ali", vm.awaitState { it.session != null }.session!!.countedBy)
    }

    @Test
    fun `saving with no item asks for one`() {
        startCount()
        vm.onQuantityChange("4")
        vm.save()
        assertEquals(Messages.NO_ITEM, vm.awaitState { it.itemError != null }.itemError)
        assertTrue(lines().isEmpty())
    }

    @Test
    fun `an empty or bad quantity is not saved and says why`() {
        startCount()
        vm.selectItem("STA-001")
        mapOf(
            "" to Messages.QUANTITY_EMPTY,
            "   " to Messages.QUANTITY_EMPTY,
            "2.5" to Messages.QUANTITY_NOT_WHOLE,
            "-3" to Messages.QUANTITY_NEGATIVE,
            "100000" to Messages.QUANTITY_TOO_LARGE,
        ).forEach { (typed, message) ->
            vm.onQuantityChange(typed)
            vm.save()
            vm.awaitState { it.quantity == typed && it.quantityError == message }
        }
        assertTrue(lines().isEmpty())
        // Typing again clears the message.
        vm.onQuantityChange("3")
        assertNull(vm.awaitState { it.quantity == "3" }.quantityError)
    }

    @Test
    fun `a valid count is saved straight away and the form is cleared`() {
        startCount()
        vm.selectItem("STA-001")
        vm.onQuantityChange("25")
        vm.save()
        val state = vm.awaitState {
            it.counted.isNotEmpty() && it.snackbar == Messages.saved(25, "ream", "A4 copy paper 80 gsm")
        }
        assertEquals(25, state.counted.single().counted)
        assertNull(state.selected)
        assertEquals("", state.quantity)
        assertEquals(25, lines().single().counted)
    }

    @Test
    fun `zero is a valid count`() {
        startCount()
        vm.selectItem("SPO-002")
        vm.onQuantityChange("0")
        vm.save()
        assertEquals(0, vm.awaitState { it.counted.isNotEmpty() }.counted.single().counted)
    }

    @Test
    fun `counting an item again shows the earlier count and replaces it`() {
        startCount()
        vm.selectItem("LAB-001")
        vm.onQuantityChange("10")
        vm.save()
        vm.awaitState { it.counted.isNotEmpty() && it.selected == null }

        vm.selectItem("LAB-001")
        assertEquals(10, vm.awaitState { it.selected != null }.previousCount!!.counted)
        vm.onQuantityChange("12")
        vm.save()
        val state = vm.awaitState { it.counted.singleOrNull()?.counted == 12 }
        assertEquals(1, state.counted.size)
    }

    @Test
    fun `scans are checked before an item is chosen`() {
        startCount()
        vm.onScanned("STA-001", nowMillis = 0)
        assertNull("ignored while the scanner is closed", vm.awaitState { true }.selected)

        vm.openScanner()
        vm.onScanned(null, nowMillis = 10_000)
        assertEquals(Messages.SCAN_UNREADABLE, vm.awaitState { it.scanMessage != null }.scanMessage)

        vm.onScanned("5901234123457", nowMillis = 20_000)
        assertEquals(Messages.notALabel("5901234123457"), vm.awaitState { it.scanMessage!!.contains("5901") }.scanMessage)

        vm.onScanned("STA-999", nowMillis = 30_000)
        val unknown = vm.awaitState { it.scanMessage == Messages.unknownCode("STA-999") }
        assertTrue("the scanner stays open so the keeper can try again", unknown.scannerOpen)
        assertNull(unknown.selected)

        vm.onScanned(" sta-001 ", nowMillis = 40_000)
        val found = vm.awaitState { it.selected != null }
        assertEquals("STA-001", found.selected!!.code)
        assertFalse(found.scannerOpen)
        assertNull(found.scanMessage)
    }

    @Test
    fun `camera problems explain how to go on`() {
        startCount()
        vm.onCameraDenied(permanently = false)
        vm.awaitState { it.itemError == Messages.CAMERA_DENIED && !it.cameraBlocked }
        vm.onCameraDenied(permanently = true)
        vm.awaitState { it.itemError == Messages.CAMERA_BLOCKED && it.cameraBlocked }
        vm.onNoCamera()
        vm.awaitState { it.itemError == Messages.NO_CAMERA }
        vm.openScanner()
        vm.onScannerFailed()
        vm.awaitState { it.itemError == Messages.CAMERA_FAILED && !it.scannerOpen }
    }

    @Test
    fun `finishing closes the count and reports differences`() {
        startCount()
        val expected = runBlocking { db.items().get("STA-001")!!.expectedQuantity }
        vm.selectItem("STA-001")
        vm.onQuantityChange((expected + 1).toString())
        vm.save()
        vm.awaitState { it.counted.size == 1 }
        vm.finish()
        vm.awaitState { it.session == null && it.snackbar == Messages.finished(1, 1) }
    }

    @Test
    fun `the open count and its lines come back after the app is killed`() {
        val file = "kill-test.db"
        context.deleteDatabase(file)
        val first = Room.databaseBuilder(context, StoreRoomDatabase::class.java, file).build()
        val before = newViewModel(first)
        before.awaitState { it.items.size == 60 }
        before.startSession("Mrs Khan")
        before.awaitState { it.session != null }
        before.selectItem("CLN-003")
        before.onQuantityChange("150")
        before.save()
        before.awaitState { it.counted.isNotEmpty() }
        // "Kill": drop the view model and close the database file.
        stores.last().clear()
        first.close()

        val reopened = Room.databaseBuilder(context, StoreRoomDatabase::class.java, file).build()
            .also { databases += it }
        val after = newViewModel(reopened).awaitState { it.session != null && it.counted.isNotEmpty() }
        assertEquals("Mrs Khan", after.session!!.countedBy)
        assertEquals("CLN-003", after.counted.single().code)
        assertEquals(150, after.counted.single().counted)
    }

    @Test
    fun `the chosen item and typed quantity come back from saved state`() {
        startCount()
        val saved = SavedStateHandle()
        val before = newViewModel(db, saved)
        before.selectItem("ART-004")
        before.onQuantityChange("31")
        before.awaitState { it.quantity == "31" }

        // Android restores the saved values into the new process's view model.
        val restored = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        val after = newViewModel(db, restored).awaitState { it.selected != null }
        assertEquals("ART-004", after.selected!!.code)
        assertEquals("31", after.quantity)
    }
}
