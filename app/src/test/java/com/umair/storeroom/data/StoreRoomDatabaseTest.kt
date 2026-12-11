package com.umair.storeroom.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StoreRoomDatabaseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: StoreRoomDatabase
    private var clock = 1_000L
    private var ids = 0
    private lateinit var counts: StockCounts

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(context, StoreRoomDatabase::class.java).build()
        counts = StockCounts(db, now = { clock }, newId = { "session-${++ids}" })
    }

    @After
    fun close() = db.close()

    private suspend fun loadSampleItems() =
        SampleItems.loadIfEmpty(db, { context.assets.open(SampleItems.ASSET) }, now = 0)

    @Test
    fun `sample items load once into an empty database`() = runTest {
        assertEquals(60, loadSampleItems())
        assertEquals(0, loadSampleItems())
        assertEquals(60, db.items().count())

        val listed = db.items().observeAll().first()
        assertEquals(listed.sortedWith(compareBy({ it.category }, { it.name })), listed)
    }

    @Test
    fun `a count line keeps the expected quantity from when it was counted`() = runTest {
        loadSampleItems()
        val expected = db.items().get("STA-001")!!.expectedQuantity
        val session = counts.start("Mrs Khan")
        counts.record(session.id, "STA-001", counted = expected - 2)

        db.items().setExpectedQuantity("STA-001", expected + 50, now = 2_000)

        assertEquals(
            listOf(CountDifference("STA-001", "A4 copy paper 80 gsm", "ream", expected, expected - 2)),
            counts.differences(session.id),
        )
        assertEquals(-2, counts.differences(session.id).single().difference)
    }

    @Test
    fun `counting an item again replaces its line`() = runTest {
        loadSampleItems()
        val session = counts.start("Mr Ali")
        counts.record(session.id, "LAB-002", counted = 3)
        clock = 5_000
        counts.record(session.id, "LAB-002", counted = 7)

        val lines = db.counts().observeLines(session.id).first()
        assertEquals(1, lines.size)
        assertEquals(7, lines.single().countedQuantity)
        assertEquals(5_000, lines.single().countedAt)
    }

    @Test
    fun `items that match are not differences`() = runTest {
        loadSampleItems()
        val session = counts.start("Mr Ali")
        val item = db.items().get("SPO-001")!!
        counts.record(session.id, item.code, counted = item.expectedQuantity)
        assertTrue(counts.differences(session.id).isEmpty())
    }

    @Test
    fun `bad counts are rejected`() = runTest {
        loadSampleItems()
        val session = counts.start("Mr Ali")
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { counts.record(session.id, "STA-001", counted = -1) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { counts.record(session.id, "NOPE-999", counted = 1) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { counts.record("no-such-session", "STA-001", counted = 1) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { counts.start(" ") }
        }
    }

    @Test
    fun `a finished session cannot be changed`() = runTest {
        loadSampleItems()
        val session = counts.start("Mrs Khan")
        assertEquals(session, db.counts().openSession())
        counts.finish(session.id)

        assertNull(db.counts().openSession())
        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { counts.record(session.id, "STA-001", counted = 1) }
        }
        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { counts.finish(session.id) }
        }
    }

    @Test
    fun `deleting a session deletes its lines`() = runTest {
        loadSampleItems()
        val session = counts.start("Mrs Khan")
        counts.record(session.id, "STA-001", counted = 1)
        db.counts().deleteSession(session.id)
        assertTrue(db.counts().observeLines(session.id).first().isEmpty())
    }

    @Test
    fun `an item with count history cannot be deleted`() = runTest {
        loadSampleItems()
        val session = counts.start("Mrs Khan")
        counts.record(session.id, "CLN-001", counted = 1)
        try {
            db.items().delete("CLN-001")
            fail("Deleting a counted item should fail")
        } catch (expected: SQLiteConstraintException) {
        }
        assertEquals(1, db.items().delete("CLN-002"))
    }

    @Test
    fun `a duplicate item code is rejected`() = runTest {
        loadSampleItems()
        val copy = db.items().get("STA-001")!!.copy(name = "Duplicate")
        try {
            db.items().insertAll(listOf(copy))
            fail("A duplicate code should fail")
        } catch (expected: SQLiteConstraintException) {
        }
        assertEquals("A4 copy paper 80 gsm", db.items().get("STA-001")!!.name)
    }
}
