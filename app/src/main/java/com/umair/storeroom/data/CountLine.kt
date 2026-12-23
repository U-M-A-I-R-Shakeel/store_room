package com.umair.storeroom.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * How many of one item were found in one count session.
 *
 * There is at most one line per item per session (composite primary key),
 * so counting an item again replaces its line instead of adding a second one.
 * [expectedQuantity] is copied from the item when the line is saved, so the
 * difference stays correct after the item's expected quantity changes.
 */
@Entity(
    tableName = "count_lines",
    primaryKeys = ["session_id", "item_code"],
    foreignKeys = [
        ForeignKey(
            entity = CountSession::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Item::class,
            parentColumns = ["code"],
            childColumns = ["item_code"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("item_code")],
)
data class CountLine(
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "item_code") val itemCode: String,
    @ColumnInfo(name = "expected_quantity") val expectedQuantity: Int,
    @ColumnInfo(name = "counted_quantity") val countedQuantity: Int,
    @ColumnInfo(name = "counted_at") val countedAt: Long,
)

/** A counted item whose count differs from what was expected. */
data class CountDifference(
    val code: String,
    val name: String,
    val unit: String,
    val expected: Int,
    val counted: Int,
) {
    val difference: Int get() = counted - expected
}

/** One item already counted in a session, as the count screen lists it. */
data class CountedItem(
    val code: String,
    val name: String,
    val unit: String,
    val counted: Int,
    val countedAt: Long,
    /** Null only for lines saved before sync existed. */
    val syncStatus: SyncStatus? = null,
)
