package com.umair.storeroom.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SampleItemsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun assetItems() = SampleItems.parse(
        context.assets.open(SampleItems.ASSET).bufferedReader().use { it.readText() },
        now = 0,
    )

    @Test
    fun `the generated file has about 60 valid items`() {
        val items = assetItems()
        assertEquals(60, items.size)
        assertEquals(items.size, items.map { it.code }.toSet().size)
        assertTrue(items.all { it.name.isNotBlank() && it.unit.isNotBlank() && it.expectedQuantity >= 0 })
        assertTrue(items.all { Regex("[A-Z]{3}-\\d{3}").matches(it.code) })
        assertEquals(7, items.map { it.category }.toSet().size)
    }

    @Test
    fun `parse reads one item per line`() {
        val items = SampleItems.parse(
            "code,name,category,unit,expected_quantity\nSTA-001,Eraser,Stationery,pcs,12\n",
            now = 5,
        )
        assertEquals(listOf(Item("STA-001", "Eraser", "Stationery", "pcs", 12, 5)), items)
    }

    @Test
    fun `parse rejects a wrong header, missing fields and bad quantities`() {
        assertThrows(IllegalArgumentException::class.java) { SampleItems.parse("code,name\n", 0) }
        assertThrows(IllegalArgumentException::class.java) {
            SampleItems.parse("code,name,category,unit,expected_quantity\nSTA-001,Eraser,pcs,12\n", 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SampleItems.parse("code,name,category,unit,expected_quantity\nSTA-001,Eraser,Stationery,pcs,-1\n", 0)
        }
    }
}
