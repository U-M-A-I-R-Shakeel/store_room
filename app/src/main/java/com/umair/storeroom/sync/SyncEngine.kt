package com.umair.storeroom.sync

import androidx.room.withTransaction
import com.umair.storeroom.data.StoreRoomDatabase
import com.umair.storeroom.data.SyncLogEntry
import com.umair.storeroom.data.SyncOutcome
import com.umair.storeroom.data.SyncQueueEntry
import com.umair.storeroom.data.SyncStatus
import com.umair.storeroom.data.Winner
import java.io.IOException

/**
 * Sends queued count lines to the server, one at a time, and logs every try.
 *
 * - Accepted: the line is SYNCED.
 * - Conflict (the server expects a different quantity): the line waits as a
 *   CONFLICT until the store keeper chooses in [choose]. Nothing is changed
 *   on either side until then.
 * - No connection or a 5xx reply: the line stays PENDING and the caller
 *   (the WorkManager worker) is told to retry later.
 * - Any other 4xx: the line is FAILED and not retried.
 */
class SyncEngine(
    private val db: StoreRoomDatabase,
    private val api: SyncApi,
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Result { DONE, RETRY }

    suspend fun syncPending(): Result = try {
        sendPending()
    } finally {
        db.sync().trimLog(LOG_LIMIT)
    }

    private suspend fun sendPending(): Result {
        var retry = false
        for (entry in db.sync().pending()) {
            val upload = entry.toUpload()
            val reply = try {
                when (val winner = entry.resolution) {
                    null -> api.send(upload)
                    else -> api.resolve(upload, winner, entry.phoneExpected)
                }
            } catch (e: IOException) {
                val message = "No connection to the server (${e.message ?: e.javaClass.simpleName}). Will retry."
                db.sync().failedAttempt(entry.sessionId, entry.itemCode, message, now())
                log(entry, SyncOutcome.NETWORK_ERROR, null, message)
                // Everything else would fail the same way: stop and retry later.
                return Result.RETRY
            }
            when (reply) {
                is SendResult.Accepted -> {
                    finish(entry, SyncStatus.SYNCED, reply.serverExpected, null)
                    if (entry.resolution == null) {
                        log(entry, SyncOutcome.SYNCED, 200, "Accepted by the server.")
                    } else {
                        log(entry, SyncOutcome.RESOLVED, 200, resolvedMessage(entry))
                    }
                }
                is SendResult.Conflict -> {
                    val message = "The server expects ${reply.serverExpected}, this phone expected " +
                        "${entry.phoneExpected}. Waiting for the store keeper to choose."
                    finish(entry, SyncStatus.CONFLICT, reply.serverExpected, message)
                    log(entry, SyncOutcome.CONFLICT, 409, message)
                }
                is SendResult.ServerError -> {
                    val message = "Server error ${reply.httpStatus}: ${reply.message}. Will retry."
                    db.sync().failedAttempt(entry.sessionId, entry.itemCode, message, now())
                    log(entry, SyncOutcome.SERVER_ERROR, reply.httpStatus, message)
                    retry = true
                }
                is SendResult.Rejected -> {
                    val message = "Refused by the server (${reply.httpStatus}): ${reply.message}. Not retried."
                    finish(entry, SyncStatus.FAILED, null, message)
                    log(entry, SyncOutcome.REJECTED, reply.httpStatus, message)
                }
            }
        }
        return if (retry) Result.RETRY else Result.DONE
    }

    /**
     * The store keeper's decision on a conflict. The rule: their choice wins.
     *
     * - [Winner.PHONE]: keep the phone's expected quantity; the server is told
     *   to use it.
     * - [Winner.SERVER]: the phone takes the server's expected quantity, for the
     *   item and for this count line (so its difference is worked out against
     *   it), then tells the server it agrees.
     *
     * Either way the decision is queued, so it is sent even if the phone is
     * offline now.
     */
    suspend fun choose(sessionId: String, itemCode: String, winner: Winner) = db.withTransaction {
        val entry = db.sync().get(sessionId, itemCode)
            ?: throw IllegalArgumentException("Nothing queued for $itemCode")
        check(entry.status == SyncStatus.CONFLICT) { "$itemCode is not in conflict" }
        val server = checkNotNull(entry.serverExpected)
        val expected = when (winner) {
            Winner.PHONE -> entry.phoneExpected
            Winner.SERVER -> {
                db.items().setExpectedQuantity(itemCode, server, now())
                db.counts().setLineExpected(sessionId, itemCode, server)
                server
            }
        }
        db.sync().save(
            entry.copy(
                status = SyncStatus.PENDING,
                resolution = winner,
                phoneExpected = expected,
                revision = entry.revision + 1,
                updatedAt = now(),
            ),
        )
    }

    private suspend fun finish(entry: SyncQueueEntry, status: SyncStatus, serverExpected: Int?, error: String?) {
        db.sync().finish(entry.sessionId, entry.itemCode, entry.revision, status, serverExpected, error, now())
    }

    private fun resolvedMessage(entry: SyncQueueEntry) = when (entry.resolution) {
        Winner.PHONE -> "Conflict settled: the phone's ${entry.phoneExpected} was kept and sent to the server."
        Winner.SERVER -> "Conflict settled: the server's ${entry.phoneExpected} is now used on the phone."
        null -> ""
    }

    private suspend fun log(entry: SyncQueueEntry, outcome: SyncOutcome, httpStatus: Int?, message: String) =
        db.sync().log(
            SyncLogEntry(
                at = now(),
                sessionId = entry.sessionId,
                itemCode = entry.itemCode,
                outcome = outcome,
                httpStatus = httpStatus,
                message = message,
            ),
        )

    companion object {
        /** How many sync attempts the log keeps. */
        const val LOG_LIMIT = 1_000
    }

    private fun SyncQueueEntry.toUpload() = CountUpload(
        lineId = lineId,
        sessionId = sessionId,
        itemCode = itemCode,
        countedQuantity = countedQuantity,
        phoneExpected = phoneExpected,
        countedAt = countedAt,
        countedBy = countedBy,
    )
}
