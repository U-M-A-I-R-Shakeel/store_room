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

    @Query("SELECT * FROM count_sessions WHERE id = :id")
    suspend fun getSession(id: String): CountSession?

    @Query("SELECT * FROM count_sessions WHERE finished_at IS NULL ORDER BY started_at DESC LIMIT 1")
    suspend fun openSession(): CountSession?

    /** Returns 1 if the session was open and is now finished, otherwise 0. */
    @Query("UPDATE count_sessions SET finished_at = :at WHERE id = :id AND finished_at IS NULL")
    suspend fun finishSession(id: String, at: Long): Int

    @Query("DELETE FROM count_sessions WHERE id = :id")
    suspend fun deleteSession(id: String): Int

    @Upsert
    suspend fun saveLine(line: CountLine)

    @Query("SELECT * FROM count_lines WHERE session_id = :sessionId ORDER BY item_code")
    fun observeLines(sessionId: String): Flow<List<CountLine>>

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
