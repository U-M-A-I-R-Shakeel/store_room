package com.umair.storeroom

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.umair.storeroom.count.CountUiState
import com.umair.storeroom.count.CountViewModel
import com.umair.storeroom.count.Messages
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StoreRoomDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On a phone or emulator: a label image goes through the same ML Kit
 * scanner as the camera, into the count screen's logic, and the saved count
 * is still in the database file after it is closed and opened again.
 */
@RunWith(AndroidJUnit4::class)
class ScanToSavedCountTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun scan(text: String): String? {
        val matrix = MultiFormatWriter().encode(text, BarcodeFormat.CODE_128, 600, 200)
        val bitmap = Bitmap.createBitmap(matrix.width + 80, matrix.height + 80, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        for (x in 0 until matrix.width) for (y in 0 until matrix.height) {
            if (matrix[x, y]) bitmap.setPixel(x + 40, y + 40, Color.BLACK)
        }
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build(),
        )
        return try {
            Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0))).single().rawValue
        } finally {
            scanner.close()
        }
    }

    private fun CountViewModel.awaitState(test: (CountUiState) -> Boolean) =
        runBlocking { withTimeout(10_000) { state.first { !it.loading && test(it) } } }

    private fun onMain(block: () -> Unit) =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Test
    fun aScannedLabelIsSavedAndStillThereAfterReopening() {
        val file = "scan-test.db"
        context.deleteDatabase(file)
        val db = Room.databaseBuilder(context, StoreRoomDatabase::class.java, file).build()
        val store = ViewModelStore()
        val vm = ViewModelProvider(
            store,
            viewModelFactory {
                initializer { CountViewModel(db, SavedStateHandle(), { context.assets.open(SampleItems.ASSET) }) }
            },
        )[CountViewModel::class.java]

        vm.awaitState { it.items.size == 60 }
        onMain { vm.startSession("Test keeper") }
        vm.awaitState { it.session != null }
        onMain { vm.openScanner() }

        // An unknown code is reported and nothing is chosen.
        val unknown = scan("STA-999")
        onMain { vm.onScanned(unknown) }
        vm.awaitState { it.scanMessage == Messages.unknownCode("STA-999") && it.selected == null }

        // The real label chooses the item and closes the scanner.
        val label = scan("STA-001")
        onMain { vm.onScanned(label) }
        vm.awaitState { it.selected?.code == "STA-001" && !it.scannerOpen }

        // An empty quantity is refused with a message, then a real one is saved.
        onMain { vm.save() }
        vm.awaitState { it.quantityError == Messages.QUANTITY_EMPTY }
        onMain {
            vm.onQuantityChange("12")
            vm.save()
        }
        vm.awaitState { it.counted.singleOrNull()?.counted == 12 }

        store.clear()
        db.close()

        val reopened = Room.databaseBuilder(context, StoreRoomDatabase::class.java, file).build()
        try {
            val lines = runBlocking {
                val session = reopened.counts().openSession()!!
                reopened.counts().observeCounted(session.id).first()
            }
            assertEquals("STA-001", lines.single().code)
            assertEquals(12, lines.single().counted)
        } finally {
            reopened.close()
            context.deleteDatabase(file)
        }
    }
}
