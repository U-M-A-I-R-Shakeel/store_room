package com.umair.storeroom

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.umair.storeroom.count.CountInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on a phone or emulator: the same ML Kit scanner the camera uses must
 * read a printed shelf label, and the app must tell it apart from other
 * barcodes. The images are drawn here with ZXing, so no camera is needed.
 */
@RunWith(AndroidJUnit4::class)
class BarcodeDecodingTest {
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build(),
    )

    @After
    fun close() = scanner.close()

    private fun barcode(text: String, format: BarcodeFormat): Bitmap {
        val matrix = MultiFormatWriter().encode(text, format, 600, 200)
        val bitmap = Bitmap.createBitmap(matrix.width + 80, matrix.height + 80, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        for (x in 0 until matrix.width) for (y in 0 until matrix.height) {
            if (matrix[x, y]) bitmap.setPixel(x + 40, y + 40, Color.BLACK)
        }
        return bitmap
    }

    private fun read(bitmap: Bitmap): List<String?> =
        Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0))).map { it.rawValue }

    @Test
    fun aCode128ShelfLabelReadsAsItsItemCode() {
        val values = read(barcode("STA-001", BarcodeFormat.CODE_128))
        assertEquals(listOf("STA-001"), values)
        assertEquals(CountInput.Scan.Code("STA-001"), CountInput.readScan(values.single()))
    }

    @Test
    fun aQrShelfLabelAlsoWorks() {
        val values = read(barcode("LAB-012", BarcodeFormat.QR_CODE))
        assertEquals(CountInput.Scan.Code("LAB-012"), CountInput.readScan(values.single()))
    }

    @Test
    fun aProductBarcodeIsReadButIsNotALabel() {
        val values = read(barcode("5901234123457", BarcodeFormat.EAN_13))
        assertEquals(CountInput.Scan.NotALabel("5901234123457"), CountInput.readScan(values.single()))
    }

    @Test
    fun aBlankImageFindsNothing() {
        val blank = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertTrue(read(blank).isEmpty())
    }
}
