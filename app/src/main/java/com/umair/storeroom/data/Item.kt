package com.umair.storeroom.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Something kept in the store room.
 *
 * [code] is the primary key because it is what is printed on the shelf
 * label, so it is the same on every device (see docs/adr/0001).
 * [expectedQuantity] is a whole number in [unit] (e.g. 12 boxes).
 */
@Entity(tableName = "items", indices = [Index("category")])
data class Item(
    @PrimaryKey val code: String,
    val name: String,
    val category: String,
    val unit: String,
    @ColumnInfo(name = "expected_quantity") val expectedQuantity: Int,
    /** Epoch milliseconds (UTC) of the last change, for syncing later. */
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)
