package com.umair.storeroom

import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.umair.storeroom.data.Item
import com.umair.storeroom.data.SampleItems
import com.umair.storeroom.data.StockCounts
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Not a test: fills the installed app with a long sample list (2,000 items,
 * a finished count of 1,500 of them) to try the report screen by hand on a
 * small, slow phone. All sample data. Skipped unless asked for:
 *
 *   ./gradlew installDebug installDebugAndroidTest
 *   adb shell am instrument -w -e seedLongList true \
 *       -e class com.umair.storeroom.SeedLongList \
 *       com.umair.storeroom.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class SeedLongList {
    @Test
    fun seed() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seedLongList") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as StoreRoomApp
        val db = app.database
        SampleItems.loadIfEmpty(db, { app.assets.open(SampleItems.ASSET) })
        if (db.items().get("LNG-0001") != null) return@runBlocking
        db.items().insertAll(
            (1..1940).map { Item("LNG-%04d".format(it), "Long list item $it", "Extra ${it % 12}", "pcs", it % 50, 0) },
        )
        val counts = StockCounts(db)
        val session = counts.start("Sample keeper")
        db.withTransaction {
            (1..1500).forEach { n ->
                val expected = n % 50
                val counted = when {
                    n % 10 == 0 -> maxOf(0, expected - 3)
                    n % 25 == 0 -> expected + 2
                    else -> expected
                }
                counts.record(session.id, "LNG-%04d".format(n), counted)
            }
        }
        counts.finish(session.id)
    }
}
