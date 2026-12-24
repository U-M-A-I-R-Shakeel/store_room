package com.umair.storeroom.report

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.umair.storeroom.data.Item
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StockCounts
import com.umair.storeroom.data.StoreRoomDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReportDataTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: StoreRoomDatabase
    private var clock = 1_000L
    private lateinit var counts: StockCounts

    @Before
    fun open() = runTest {
        db = Room.inMemoryDatabaseBuilder(context, StoreRoomDatabase::class.java).build()
        SampleItems.loadIfEmpty(db, { context.assets.open(SampleItems.ASSET) }, now = 0)
        counts = StockCounts(db, now = { clock++ })
    }

    @After
    fun close() = db.close()

    @Test
    fun `every item is in the report, counted or not`() = runTest {
        val session = counts.start("Mrs Khan")
        counts.record(session.id, "STA-001", 20)
        val rows = db.reports().observeRows(session.id).first()
        assertEquals(60, rows.size)
        assertEquals(20, rows.first { it.code == "STA-001" }.counted)
        assertNull(rows.first { it.code == "STA-002" }.counted)
    }

    @Test
    fun `a counted item keeps the expected quantity from when it was counted`() = runTest {
        val session = counts.start("Mrs Khan")
        val before = db.items().get("STA-001")!!.expectedQuantity
        counts.record(session.id, "STA-001", 20)
        db.items().setExpectedQuantity("STA-001", before + 100, now = 5)
        db.items().setExpectedQuantity("STA-002", 1, now = 5)
        val rows = db.reports().observeRows(session.id).first().associateBy { it.code }
        assertEquals(before, rows.getValue("STA-001").expected)
        assertEquals("uncounted items show today's value", 1, rows.getValue("STA-002").expected)
    }

    @Test
    fun `sessions are listed newest first with how many lines they have`() = runTest {
        val first = counts.start("Mr Ali")
        counts.record(first.id, "ART-001", 1)
        counts.finish(first.id)
        val second = counts.start("Mrs Khan")
        val sessions = db.reports().observeSessions().first()
        assertEquals(listOf(second.id, first.id), sessions.map { it.id })
        assertEquals(listOf(0, 1), sessions.map { it.lines })
    }

    @Test
    fun `a long list of 2000 items builds quickly`() = runTest {
        db.items().insertAll(
            (1..1940).map { Item("LNG-%04d".format(it), "Long list item $it", "Extra ${it % 12}", "pcs", it % 50, 0) },
        )
        val session = counts.start("Mrs Khan")
        (1..1500).forEach { counts.record(session.id, "LNG-%04d".format(it), (it * 7) % 50) }

        val started = System.nanoTime()
        val report = Report(db.reports().observeSessions().first().first(), db.reports().observeRows(session.id).first())
        val millis = (System.nanoTime() - started) / 1_000_000
        assertEquals(2000, report.lines.size)
        assertEquals(1500, report.summary.counted)
        assertEquals(500, report.summary.notCounted)
        assertTrue("query and sort took $millis ms", millis < 2_000)
    }

    @Test
    fun `exporting writes the CSV and shares it through the file provider`() = runTest {
        val session = counts.start("Mrs Khan")
        counts.record(session.id, "STA-001", 20)
        val report = Report(db.reports().observeSessions().first().first(), db.reports().observeRows(session.id).first())

        val file = ReportShare.writeFile(context, report)
        assertTrue(file.readText().startsWith("\uFEFF" + CsvReport.HEADER.joinToString(",")))
        assertEquals(61, file.readText().split("\r\n").count { it.isNotEmpty() })

        val chooser = ReportShare.shareIntent(context, file)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/*", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.reports", uri.authority)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
