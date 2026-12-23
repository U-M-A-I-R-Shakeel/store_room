package com.umair.storeroom.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CountDao {
    @Insert
    suspend fun insertSession(session: CountSession)

    @Query("UPDATE count_lines SET expected_quantity = :expected WHERE session_id = :sessionId AND item_code = :itemCode")
    suspend fun setLineExpected(sessionId: String, itemCode: String, expected: Int): Int

    @Query("SELECT * FROM count_sessions WHERE id = :id")
    suspend fun getSession(id: String): CountSession?

    @Query("SELECT * FROM count_sessions WHERE finished_at IS NULL ORDER BY started_at DESC LIMIT 1")
    suspend fun openSession(): CountSession?

    /** The session being counted, if any. The app reopens it after being killed. */
    @Query("SELECT * FROM count_sessions WHERE finished_at IS NULL ORDER BY started_at DESC LIMIT 1")
    fun observeOpenSession(): Flow<CountSession?>

    /** Returns 1 if the session was open and is now finished, otherwise 0. */
    @Query("UPDATE count_sessions SET finished_at = :at WHERE id = :id AND finished_at IS NULL")
    suspend fun finishSession(id: String, at: Long): Int

    @Query("DELETE FROM count_sessions WHERE id = :id")
    suspend fun deleteSession(id: String): Int

    @Upsert
    suspend fun saveLine(line: CountLine)

    @Query("SELECT * FROM count_lines WHERE session_id = :sessionId ORDER BY item_code")
    fun observeLines(sessionId: String): Flow<List<CountLine>>

    /** What has been counted so far, most recent first, without expected quantities. */
    @Query(
        """
        SELECT i.code, i.name, i.unit, l.counted_quantity AS counted, l.counted_at AS countedAt,
               q.status AS syncStatus
        FROM count_lines l JOIN items i ON i.code = l.item_code
        LEFT JOIN sync_queue q ON q.session_id = l.session_id AND q.item_code = l.item_code
        WHERE l.session_id = :sessionId
        ORDER BY l.counted_at DESC, i.code
        """,
    )
    fun observeCounted(sessionId: String): Flow<List<CountedItem>>

    @Query(
        """
        SELECT i.code, i.name, i.unit,
               l.expected_quantity AS expected, l.counted_quantity AS counted
        FROM count_lines l JOIN items i ON i.code = l.item_code
        WHERE l.session_id = :sessionId AND l.counted_quantity != l.expected_quantity
        ORDER BY i.code
        """,
    )
    suspend fun differences(sessionId: String): List<CountDifference>
}
