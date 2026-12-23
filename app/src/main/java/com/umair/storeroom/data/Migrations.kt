package com.umair.storeroom.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 2 adds sync. Counts saved before the update are put in the queue
 * too, so they also reach the server.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_queue` (`session_id` TEXT NOT NULL, `item_code` TEXT NOT NULL, " +
                "`counted_quantity` INTEGER NOT NULL, `phone_expected` INTEGER NOT NULL, " +
                "`counted_at` INTEGER NOT NULL, `counted_by` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                "`resolution` TEXT, `server_expected` INTEGER, `attempts` INTEGER NOT NULL, `last_error` TEXT, " +
                "`revision` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, " +
                "PRIMARY KEY(`session_id`, `item_code`), FOREIGN KEY(`session_id`, `item_code`) " +
                "REFERENCES `count_lines`(`session_id`, `item_code`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_queue_status` ON `sync_queue` (`status`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`at` INTEGER NOT NULL, `session_id` TEXT NOT NULL, `item_code` TEXT NOT NULL, " +
                "`outcome` TEXT NOT NULL, `http_status` INTEGER, `message` TEXT NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_log_at` ON `sync_log` (`at`)")
        db.execSQL(
            """
            INSERT INTO sync_queue (session_id, item_code, counted_quantity, phone_expected, counted_at,
                                    counted_by, status, attempts, revision, updated_at)
            SELECT l.session_id, l.item_code, l.counted_quantity, l.expected_quantity, l.counted_at,
                   s.counted_by, 'PENDING', 0, 1, l.counted_at
            FROM count_lines l JOIN count_sessions s ON s.id = l.session_id
            """.trimIndent(),
        )
    }
}
