package com.umair.storeroom.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StockCounts
import com.umair.storeroom.data.StoreRoomDatabase
import com.umair.storeroom.data.SyncOutcome
import com.umair.storeroom.data.SyncStatus
import com.umair.storeroom.data.Winner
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
import java.io.IOException

/** A server that answers from a script, and remembers what it was sent. */
private class FakeApi : SyncApi {
    val sent = mutableListOf<CountUpload>()
    val resolved = mutableListOf<Triple<CountUpload, Winner, Int>>()
    var serverExpected = mutableMapOf<String, Int>()
    var failWith: (() -> SendResult)? = null
    var offline = false
    var duringSend: suspend () -> Unit = {}

    override suspend fun send(line: CountUpload): SendResult {
        if (offline) throw IOException("airplane mode")
        sent += line
        duringSend()
        failWith?.let { return it() }
        val server = serverExpected[line.itemCode] ?: line.phoneExpected
        return if (server == line.phoneExpected) SendResult.Accepted(server) else SendResult.Conflict(server)
    }

    override suspend fun resolve(line: CountUpload, winner: Winner, expected: Int): SendResult {
        if (offline) throw IOException("airplane mode")
        resolved += Triple(line, winner, expected)
        if (winner == Winner.PHONE) serverExpected[line.itemCode] = expected
        return SendResult.Accepted(serverExpected[line.itemCode] ?: expected)
    }
}

@RunWith(RobolectricTestRunner::class)
class SyncEngineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: StoreRoomDatabase
    private lateinit var counts: StockCounts
    private val api = FakeApi()
    private var clock = 1_000L
    private lateinit var engine: SyncEngine
    private lateinit var session: String

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(context, StoreRoomDatabase::class.java).build()
        SampleItems.loadIfEmpty(db, { context.assets.open(SampleItems.ASSET) }, now = 0)
        counts = StockCounts(db, now = { clock++ })
        engine = SyncEngine(db, api, now = { clock++ })
        session = counts.start("Mrs Khan").id
    }

    @After
    fun close() = db.close()

    private suspend fun queued(code: String) = db.sync().get(session, code)!!
    private suspend fun log() = db.sync().observeLog().first()
    private suspend fun expected(code: String) = db.items().get(code)!!.expectedQuantity

    @Test
    fun `saving a count queues it, and a recount updates the same queue row`() = runTest {
        counts.record(session, "STA-001", 20)
        assertEquals(SyncStatus.PENDING, queued("STA-001").status)
        assertEquals(1, queued("STA-001").revision)
        counts.record(session, "STA-001", 22)
        assertEquals(22, queued("STA-001").countedQuantity)
        assertEquals(2, queued("STA-001").revision)
        assertEquals(1, db.sync().pending().size)
    }

    @Test
    fun `a count the server agrees with is synced and logged`() = runTest {
        counts.record(session, "ART-001", 3)
        assertEquals(SyncEngine.Result.DONE, engine.syncPending())
        assertEquals(SyncStatus.SYNCED, queued("ART-001").status)
        assertEquals(1, queued("ART-001").attempts)
        assertEquals(SyncOutcome.SYNCED, log().single().outcome)
        assertEquals("Mrs Khan", api.sent.single().countedBy)
        assertEquals(SyncStatus.SYNCED, db.counts().observeCounted(session).first().single().syncStatus)
    }

    @Test
    fun `offline, counts stay queued and the attempt is logged`() = runTest {
        api.offline = true
        counts.record(session, "ART-001", 3)
        counts.record(session, "ART-002", 9)
        assertEquals(SyncEngine.Result.RETRY, engine.syncPending())
        assertEquals(2, db.sync().pending().size)
        assertEquals(1, queued("ART-001").attempts)
        assertEquals("stops at the first network error", 0, queued("ART-002").attempts)
        assertEquals(SyncOutcome.NETWORK_ERROR, log().single().outcome)
        assertTrue(log().single().message.contains("airplane mode"))

        api.offline = false
        assertEquals(SyncEngine.Result.DONE, engine.syncPending())
        assertTrue(db.sync().pending().isEmpty())
        assertEquals(listOf("ART-001", "ART-002"), api.sent.map { it.itemCode })
    }

    @Test
    fun `a server error is retried and logged`() = runTest {
        counts.record(session, "ART-001", 3)
        api.failWith = { SendResult.ServerError(503, "busy") }
        assertEquals(SyncEngine.Result.RETRY, engine.syncPending())
        assertEquals(SyncStatus.PENDING, queued("ART-001").status)
        assertEquals(SyncOutcome.SERVER_ERROR, log().single().outcome)
        assertEquals(503, log().single().httpStatus)

        api.failWith = null
        assertEquals(SyncEngine.Result.DONE, engine.syncPending())
        assertEquals(SyncStatus.SYNCED, queued("ART-001").status)
        assertEquals(2, log().size)
    }

    @Test
    fun `a refused count is marked failed and not retried`() = runTest {
        counts.record(session, "ART-001", 3)
        api.failWith = { SendResult.Rejected(404, "no item with code ART-001") }
        assertEquals(SyncEngine.Result.DONE, engine.syncPending())
        assertEquals(SyncStatus.FAILED, queued("ART-001").status)
        assertTrue(db.sync().pending().isEmpty())
        assertEquals(SyncOutcome.REJECTED, log().single().outcome)
    }

    @Test
    fun `a different server quantity becomes a conflict and nothing changes yet`() = runTest {
        val phone = expected("STA-001")
        api.serverExpected["STA-001"] = phone + 10
        counts.record(session, "STA-001", 30)
        engine.syncPending()

        val entry = queued("STA-001")
        assertEquals(SyncStatus.CONFLICT, entry.status)
        assertEquals(phone + 10, entry.serverExpected)
        val conflict = db.sync().observeConflicts().first().single()
        assertEquals(phone, conflict.phoneExpected)
        assertEquals(phone + 10, conflict.serverExpected)
        assertEquals(30, conflict.countedQuantity)
        assertEquals(phone, expected("STA-001"))
        assertEquals(SyncOutcome.CONFLICT, log().single().outcome)
        assertTrue("a conflict is not retried on its own", db.sync().pending().isEmpty())
    }

    @Test
    fun `when the phone wins the server is told the phone's number`() = runTest {
        val phone = expected("STA-001")
        api.serverExpected["STA-001"] = phone + 10
        counts.record(session, "STA-001", 30)
        engine.syncPending()

        engine.choose(session, "STA-001", Winner.PHONE)
        assertEquals(SyncStatus.PENDING, queued("STA-001").status)
        engine.syncPending()

        assertEquals(Triple("STA-001", Winner.PHONE, phone), api.resolved.single().let {
            Triple(it.first.itemCode, it.second, it.third)
        })
        assertEquals(SyncStatus.SYNCED, queued("STA-001").status)
        assertEquals(phone, expected("STA-001"))
        assertEquals(phone, api.serverExpected["STA-001"])
        assertEquals(SyncOutcome.RESOLVED, log().first().outcome)
        assertTrue(db.sync().observeConflicts().first().isEmpty())
    }

    @Test
    fun `when the server wins the phone takes the server's number`() = runTest {
        val phone = expected("STA-001")
        api.serverExpected["STA-001"] = phone + 10
        counts.record(session, "STA-001", phone + 10)
        engine.syncPending()

        engine.choose(session, "STA-001", Winner.SERVER)
        engine.syncPending()

        assertEquals(phone + 10, expected("STA-001"))
        assertEquals(Winner.SERVER, api.resolved.single().second)
        assertEquals(SyncStatus.SYNCED, queued("STA-001").status)
        // The count matches the server's number, so there is no difference left.
        assertTrue(counts.differences(session).isEmpty())
    }

    @Test
    fun `a decision made offline is sent when the network is back`() = runTest {
        api.serverExpected["SPO-003"] = 99
        counts.record(session, "SPO-003", 9)
        engine.syncPending()
        api.offline = true
        engine.choose(session, "SPO-003", Winner.PHONE)
        assertEquals(SyncEngine.Result.RETRY, engine.syncPending())
        assertEquals(SyncStatus.PENDING, queued("SPO-003").status)
        api.offline = false
        engine.syncPending()
        assertEquals(SyncStatus.SYNCED, queued("SPO-003").status)
    }

    @Test
    fun `a recount while sending is not lost`() = runTest {
        counts.record(session, "ART-001", 3)
        api.duringSend = {
            api.duringSend = {}
            counts.record(session, "ART-001", 5)
        }
        engine.syncPending()
        assertEquals("the reply was about the old number", SyncStatus.PENDING, queued("ART-001").status)
        assertEquals(5, queued("ART-001").countedQuantity)
        engine.syncPending()
        assertEquals(SyncStatus.SYNCED, queued("ART-001").status)
        assertEquals(listOf(3, 5), api.sent.map { it.countedQuantity })
    }

    @Test
    fun `the log keeps only the newest entries`() = runTest {
        repeat(SyncEngine.LOG_LIMIT + 5) {
            db.sync().log(
                com.umair.storeroom.data.SyncLogEntry(
                    at = it.toLong() - 10_000, sessionId = session, itemCode = "OLD-$it",
                    outcome = SyncOutcome.NETWORK_ERROR, message = "old",
                ),
            )
        }
        counts.record(session, "ART-001", 3)
        engine.syncPending()
        val kept = db.sync().observeLog(limit = 5_000).first()
        assertEquals(SyncEngine.LOG_LIMIT, kept.size)
        assertEquals("the newest attempt is kept", SyncOutcome.SYNCED, kept.first().outcome)
        assertTrue("the oldest are gone", kept.none { it.itemCode == "OLD-0" })
    }

    @Test
    fun `deleting a session removes its queued lines`() = runTest {
        counts.record(session, "ART-001", 3)
        db.counts().deleteSession(session)
        assertNull(db.sync().get(session, "ART-001"))
    }
}
