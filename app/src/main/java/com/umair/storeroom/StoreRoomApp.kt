package com.umair.storeroom

import android.app.Application
import com.umair.storeroom.data.StoreRoomDatabase

/** Holds the one database instance for the whole process. */
class StoreRoomApp : Application() {
    val database: StoreRoomDatabase by lazy { StoreRoomDatabase.open(this) }
}
