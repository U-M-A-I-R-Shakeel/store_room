package com.umair.storeroom.data

import androidx.room.withTransaction
import java.io.InputStream

/**
 * Loads the generated sample items (app/src/main/assets/sample_items.csv,
 * made by tools/generate_sample_items.py) into an empty database.
 * All of this data is made up.
 */
object SampleItems {
    const val ASSET = "sample_items.csv"
    private const val HEADER = "code,name,category,unit,expected_quantity"

    fun parse(csv: String, now: Long): List<Item> {
        val lines = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.firstOrNull() == HEADER) { "Expected header '$HEADER', got '${lines.firstOrNull()}'" }
        return lines.drop(1).mapIndexed { index, line ->
            val fields = line.split(',')
            require(fields.size == 5) { "Line ${index + 2}: expected 5 fields, got ${fields.size}" }
            val quantity = requireNotNull(fields[4].toIntOrNull()?.takeIf { it >= 0 }) {
                "Line ${index + 2}: bad expected_quantity '${fields[4]}'"
            }
            Item(fields[0], fields[1], fields[2], fields[3], quantity, now)
        }
    }

    /** Returns how many items were loaded: 0 if the table already had items. */
    suspend fun loadIfEmpty(
        db: StoreRoomDatabase,
        open: () -> InputStream,
        now: Long = System.currentTimeMillis(),
    ): Int = db.withTransaction {
        if (db.items().count() > 0) return@withTransaction 0
        val items = parse(open().bufferedReader().use { it.readText() }, now)
        db.items().insertAll(items)
        items.size
    }
}
