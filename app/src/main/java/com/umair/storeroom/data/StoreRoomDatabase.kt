package com.umair.storeroom.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Item::class, CountSession::class, CountLine::class],
    version = 1,
    exportSchema = true,
)
abstract class StoreRoomDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
    abstract fun counts(): CountDao

    companion object {
        const val FILE_NAME = "storeroom.db"

        @Volatile private var instance: StoreRoomDatabase? = null

        fun get(context: Context): StoreRoomDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StoreRoomDatabase::class.java,
                    FILE_NAME,
                ).build().also { instance = it }
            }
    }
}
