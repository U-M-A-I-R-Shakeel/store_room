package com.umair.storeroom.data

import androidx.room.withTransaction
import java.util.UUID

/**
 * The rules for counting stock, on top of the DAOs.
 *
 * [now] and [newId] can be replaced in tests.
 */
class StockCounts(
    private val db: StoreRoomDatabase,
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend fun start(countedBy: String, note: String? = null): CountSession {
        require(countedBy.isNotBlank()) { "countedBy must not be blank" }
        val session = CountSession(
            id = newId(),
            startedAt = now(),
            countedBy = countedBy.trim(),
            note = note,
        )
        db.counts().insertSession(session)
        return session
    }

    /**
     * Saves how many of [itemCode] were found. Counting the same item again
     * in the same session replaces the earlier number.
     */
    suspend fun record(sessionId: String, itemCode: String, counted: Int): CountLine {
        require(counted >= 0) { "counted must not be negative, was $counted" }
        return db.withTransaction {
            val session = db.counts().getSession(sessionId)
                ?: throw IllegalArgumentException("No count session $sessionId")
            check(session.finishedAt == null) { "Count session $sessionId is already finished" }
            val item = db.items().get(itemCode)
                ?: throw IllegalArgumentException("No item with code $itemCode")
            val line = CountLine(
                sessionId = sessionId,
                itemCode = itemCode,
                expectedQuantity = item.expectedQuantity,
                countedQuantity = counted,
                countedAt = now(),
            )
            db.counts().saveLine(line)
            // Queue it for the server in the same transaction, so a saved
            // count can never be missing from the queue.
            val queued = db.sync().get(sessionId, itemCode)
            db.sync().save(
                SyncQueueEntry(
                    sessionId = sessionId,
                    itemCode = itemCode,
                    countedQuantity = counted,
                    phoneExpected = item.expectedQuantity,
                    countedAt = line.countedAt,
                    countedBy = session.countedBy,
                    revision = (queued?.revision ?: 0) + 1,
                    updatedAt = line.countedAt,
                ),
            )
            line
        }
    }

    suspend fun finish(sessionId: String) {
        check(db.counts().finishSession(sessionId, now()) == 1) {
            "Count session $sessionId is not open"
        }
    }

    suspend fun differences(sessionId: String): List<CountDifference> =
        db.counts().differences(sessionId)
}
