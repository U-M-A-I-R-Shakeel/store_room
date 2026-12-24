package com.umair.storeroom.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** One item in a count report: what was expected and, if counted, what was found. */
data class ReportRow(
    val code: String,
    val name: String,
    val category: String,
    val unit: String,
    /** The count line's own copy if the item was counted (ADR 0001), else the item's current value. */
    val expected: Int,
    /** Null when the item was not counted in this session. */
    val counted: Int?,
)

/** A count session as the report's session picker lists it. */
data class SessionInfo(
    val id: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val countedBy: String,
    val lines: Int,
)

@Dao
interface ReportDao {
    @Query(
        """
        SELECT s.id, s.started_at AS startedAt, s.finished_at AS finishedAt, s.counted_by AS countedBy,
               (SELECT COUNT(*) FROM count_lines l WHERE l.session_id = s.id) AS lines
        FROM count_sessions s
        ORDER BY s.started_at DESC
        """,
    )
    fun observeSessions(): Flow<List<SessionInfo>>

    /** Every item, with this session's count line if there is one. */
    @Query(
        """
        SELECT i.code, i.name, i.category, i.unit,
               COALESCE(l.expected_quantity, i.expected_quantity) AS expected,
               l.counted_quantity AS counted
        FROM items i
        LEFT JOIN count_lines l ON l.item_code = i.code AND l.session_id = :sessionId
        ORDER BY i.category, i.name
        """,
    )
    fun observeRows(sessionId: String): Flow<List<ReportRow>>
}
