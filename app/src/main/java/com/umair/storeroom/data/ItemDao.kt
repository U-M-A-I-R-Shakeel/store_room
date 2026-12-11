package com.umair.storeroom.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ItemDao {
    @Query("SELECT * FROM items ORDER BY category, name")
    fun observeAll(): Flow<List<Item>>

    @Query("SELECT * FROM items WHERE code = :code")
    suspend fun get(code: String): Item?

    @Query("SELECT COUNT(*) FROM items")
    suspend fun count(): Int

    /** Fails on a duplicate code instead of replacing the row (a replace
     *  would delete it first and break the count lines that point to it). */
    @Insert
    suspend fun insertAll(items: List<Item>)

    @Query("UPDATE items SET expected_quantity = :quantity, updated_at = :now WHERE code = :code")
    suspend fun setExpectedQuantity(code: String, quantity: Int, now: Long): Int

    @Query("DELETE FROM items WHERE code = :code")
    suspend fun delete(code: String): Int
}
