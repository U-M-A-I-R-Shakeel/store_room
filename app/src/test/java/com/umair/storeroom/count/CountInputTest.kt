package com.umair.storeroom.count

import com.umair.storeroom.count.CountInput.Quantity
import com.umair.storeroom.count.CountInput.Scan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountInputTest {
    @Test
    fun `a shelf label scan gives an item code`() {
        assertEquals(Scan.Code("STA-001"), CountInput.readScan("STA-001"))
        assertEquals(Scan.Code("LAB-012"), CountInput.readScan("  lab-012\n"))
    }

    @Test
    fun `a scan with no value is unreadable`() {
        assertEquals(Scan.Unreadable, CountInput.readScan(null))
        assertEquals(Scan.Unreadable, CountInput.readScan(""))
        assertEquals(Scan.Unreadable, CountInput.readScan("   "))
    }

    @Test
    fun `other barcodes are not labels`() {
        listOf("5901234123457", "https://example.com", "STA001", "STA-01", "STAT-001", "ST-0012").forEach {
            assertEquals(it, Scan.NotALabel(it), CountInput.readScan(it))
        }
    }

    @Test
    fun `whole numbers from 0 to 99999 are valid quantities`() {
        assertEquals(Quantity.Valid(0), CountInput.readQuantity("0"))
        assertEquals(Quantity.Valid(12), CountInput.readQuantity(" 12 "))
        assertEquals(Quantity.Valid(7), CountInput.readQuantity("007"))
        assertEquals(Quantity.Valid(99_999), CountInput.readQuantity("99999"))
        assertEquals(Quantity.Valid(0), CountInput.readQuantity("-0"))
    }

    @Test
    fun `bad quantities say what is wrong`() {
        assertEquals(Quantity.Empty, CountInput.readQuantity(""))
        assertEquals(Quantity.Empty, CountInput.readQuantity("  "))
        assertEquals(Quantity.NotAWholeNumber, CountInput.readQuantity("2.5"))
        assertEquals(Quantity.NotAWholeNumber, CountInput.readQuantity("12 boxes"))
        assertEquals(Quantity.NotAWholeNumber, CountInput.readQuantity("1,000"))
        assertEquals(Quantity.Negative, CountInput.readQuantity("-3"))
        assertEquals(Quantity.TooLarge, CountInput.readQuantity("100000"))
        assertEquals(Quantity.TooLarge, CountInput.readQuantity("99999999999999999999"))
    }

    @Test
    fun `every bad quantity has a message and a valid one has none`() {
        assertEquals(Messages.QUANTITY_EMPTY, Messages.quantityError(Quantity.Empty))
        assertEquals(Messages.QUANTITY_NOT_WHOLE, Messages.quantityError(Quantity.NotAWholeNumber))
        assertEquals(Messages.QUANTITY_NEGATIVE, Messages.quantityError(Quantity.Negative))
        assertEquals(Messages.QUANTITY_TOO_LARGE, Messages.quantityError(Quantity.TooLarge))
        assertNull(Messages.quantityError(Quantity.Valid(3)))
    }

    @Test
    fun `a long wrong barcode is shortened in the message`() {
        val message = Messages.notALabel("x".repeat(100))
        assertTrue(message, message.contains("x".repeat(24) + "…"))
        assertTrue(message.length < 140)
    }
}
