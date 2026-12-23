package com.umair.storeroom.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

enum class SyncStatus {
    /** Waiting to be sent (or re-sent after a failure or a decision). */
    PENDING,

    /** The server's expected quantity differs; the store keeper must choose. */
    CONFLICT,

    /** The server accepted it. */
    SYNCED,

    /** The server refused it for good (e.g. it doesn't know the item). Not retried. */
    FAILED,
}

/** Which expected quantity the store keeper chose in a conflict. */
enum class Winner { PHONE, SERVER }

/**
 * One count line that has to reach the server: the outbox.
 *
 * Written in the same transaction as the count line itself, so a count is
 * never saved without also being queued. There is one row per count line;
 * counting the item again updates the row and bumps [revision], so the
 * newest number is the one sent. See docs/adr/0003.
 */
@Entity(
    tableName = "sync_queue",
    primaryKeys = ["session_id", "item_code"],
    foreignKeys = [
        ForeignKey(
            entity = CountLine::class,
            parentColumns = ["session_id", "item_code"],
            childColumns = ["session_id", "item_code"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("status")],
)
data class SyncQueueEntry(
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "item_code") val itemCode: String,
    @ColumnInfo(name = "counted_quantity") val countedQuantity: Int,
    /** The phone's expected quantity, as on the count line. */
    @ColumnInfo(name = "phone_expected") val phoneExpected: Int,
    @ColumnInfo(name = "counted_at") val countedAt: Long,
    @ColumnInfo(name = "counted_by") val countedBy: String,
    val status: SyncStatus = SyncStatus.PENDING,
    /** Set once the store keeper has decided a conflict; sent with the next try. */
    val resolution: Winner? = null,
    /** The server's expected quantity, filled in when it reports a conflict. */
    @ColumnInfo(name = "server_expected") val serverExpected: Int? = null,
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
    /** Goes up on every change, so a reply about an older version is ignored. */
    val revision: Int = 1,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    val lineId: String get() = "$sessionId:$itemCode"
}

enum class SyncOutcome { SYNCED, RESOLVED, CONFLICT, NETWORK_ERROR, SERVER_ERROR, REJECTED }

/** One sync attempt for one count line, kept so problems can be traced. */
@Entity(tableName = "sync_log", indices = [Index("at")])
data class SyncLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "item_code") val itemCode: String,
    val outcome: SyncOutcome,
    @ColumnInfo(name = "http_status") val httpStatus: Int? = null,
    val message: String,
)

/** A conflict as the conflict screen shows it. */
data class SyncConflict(
    val sessionId: String,
    val itemCode: String,
    val name: String,
    val unit: String,
    val countedQuantity: Int,
    val phoneExpected: Int,
    val serverExpected: Int,
)

data class SyncCounts(val pending: Int, val conflicts: Int, val failed: Int, val synced: Int)

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_queue WHERE session_id = :sessionId AND item_code = :itemCode")
    suspend fun get(sessionId: String, itemCode: String): SyncQueueEntry?

    @Upsert
    suspend fun save(entry: SyncQueueEntry)

    /** Oldest count first, so lines reach the server in the order they were counted. */
    @Query("SELECT * FROM sync_queue WHERE status = 'PENDING' ORDER BY counted_at, item_code")
    suspend fun pending(): List<SyncQueueEntry>

    /**
     * Records a server reply, but only if the row is still the version that
     * was sent. Returns 0 when the item was recounted meanwhile: the new
     * number stays PENDING and goes out next.
     */
    @Query(
        """
        UPDATE sync_queue SET status = :status, server_expected = :serverExpected,
               last_error = :error, attempts = attempts + 1, updated_at = :now
        WHERE session_id = :sessionId AND item_code = :itemCode AND revision = :revision
        """,
    )
    suspend fun finish(
        sessionId: String,
        itemCode: String,
        revision: Int,
        status: SyncStatus,
        serverExpected: Int?,
        error: String?,
        now: Long,
    ): Int

    @Query(
        """
        UPDATE sync_queue SET attempts = attempts + 1, last_error = :error, updated_at = :now
        WHERE session_id = :sessionId AND item_code = :itemCode
        """,
    )
    suspend fun failedAttempt(sessionId: String, itemCode: String, error: String, now: Long)

    @Query(
        """
        SELECT COALESCE(SUM(status = 'PENDING'), 0) AS pending,
               COALESCE(SUM(status = 'CONFLICT'), 0) AS conflicts,
               COALESCE(SUM(status = 'FAILED'), 0) AS failed,
               COALESCE(SUM(status = 'SYNCED'), 0) AS synced
        FROM sync_queue
        """,
    )
    fun observeCounts(): Flow<SyncCounts>

    @Query(
        """
        SELECT q.session_id AS sessionId, q.item_code AS itemCode, i.name, i.unit,
               q.counted_quantity AS countedQuantity, q.phone_expected AS phoneExpected,
               q.server_expected AS serverExpected
        FROM sync_queue q JOIN items i ON i.code = q.item_code
        WHERE q.status = 'CONFLICT' AND q.server_expected IS NOT NULL
        ORDER BY i.code
        """,
    )
    fun observeConflicts(): Flow<List<SyncConflict>>

    @Insert
    suspend fun log(entry: SyncLogEntry)

    /** Keeps only the newest [keep] log entries, so the log can't grow forever. */
    @Query("DELETE FROM sync_log WHERE id NOT IN (SELECT id FROM sync_log ORDER BY id DESC LIMIT :keep)")
    suspend fun trimLog(keep: Int): Int

    @Query("SELECT * FROM sync_log ORDER BY at DESC, id DESC LIMIT :limit")
    fun observeLog(limit: Int = 200): Flow<List<SyncLogEntry>>
}
