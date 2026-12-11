package com.umair.storeroom.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One stock count of the store room, from start to finish.
 *
 * [id] is a UUID made on the phone, so a session can be started offline
 * without clashing with sessions from other phones. The session is open
 * while [finishedAt] is null.
 */
@Entity(tableName = "count_sessions")
data class CountSession(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "finished_at") val finishedAt: Long? = null,
    @ColumnInfo(name = "counted_by") val countedBy: String,
    val note: String? = null,
)
