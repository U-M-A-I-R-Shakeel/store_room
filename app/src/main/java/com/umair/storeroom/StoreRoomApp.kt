package com.umair.storeroom

import android.app.Application
import com.umair.storeroom.data.StoreRoomDatabase
import com.umair.storeroom.sync.HttpSyncApi
import com.umair.storeroom.sync.NetworkStatus
import com.umair.storeroom.sync.SyncEngine
import com.umair.storeroom.sync.SyncScheduler

/** Holds the one database, and the sync parts, for the whole process. */
class StoreRoomApp : Application() {
    val database: StoreRoomDatabase by lazy { StoreRoomDatabase.open(this) }
    val syncEngine: SyncEngine by lazy { SyncEngine(database, HttpSyncApi(BuildConfig.SYNC_BASE_URL)) }
    val syncScheduler: SyncScheduler by lazy { SyncScheduler(this) }
    val network: NetworkStatus by lazy { NetworkStatus(this) }
}
