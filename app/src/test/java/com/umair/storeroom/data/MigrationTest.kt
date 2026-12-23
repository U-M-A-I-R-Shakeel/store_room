package com.umair.storeroom.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Phones that already have version 1 keep their items and counts when they update. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), StoreRoomDatabase::class.java)

    @Test
    fun `version 1 data survives the move to version 2 and its counts are queued`() {
        helper.createDatabase("migrate.db", 1).use { db ->
            db.execSQL("INSERT INTO items VALUES ('STA-001', 'A4 copy paper 80 gsm', 'Stationery', 'ream', 27, 0)")
            db.execSQL("INSERT INTO count_sessions VALUES ('s1', 1, NULL, 'Mrs Khan', NULL)")
            db.execSQL("INSERT INTO count_lines VALUES ('s1', 'STA-001', 27, 25, 2)")
        }
        helper.runMigrationsAndValidate("migrate.db", 2, true, MIGRATION_1_2).use { db ->
            db.query("SELECT counted_quantity FROM count_lines WHERE item_code = 'STA-001'").use {
                it.moveToFirst()
                assertEquals(25, it.getInt(0))
            }
            // The count saved before the update is queued for the server.
            db.query("SELECT counted_quantity, phone_expected, counted_by, status FROM sync_queue").use {
                assertEquals(1, it.count)
                it.moveToFirst()
                assertEquals(25, it.getInt(0))
                assertEquals(27, it.getInt(1))
                assertEquals("Mrs Khan", it.getString(2))
                assertEquals("PENDING", it.getString(3))
            }
        }
    }
}
