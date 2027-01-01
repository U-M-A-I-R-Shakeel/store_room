package com.umair.storeroom.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.umair.storeroom.StoreRoomApp
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/** Runs [SyncEngine.syncPending] in the background, even after the app is closed. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as StoreRoomApp
        return when (app.syncEngine.syncPending()) {
            SyncEngine.Result.DONE -> Result.success()
            SyncEngine.Result.RETRY ->
                if (inputData.getBoolean(KEY_MANUAL, false)) {
                    // "Sync now" tried without waiting for a network and failed:
                    // hand over to the normal run, which waits for one.
                    app.syncScheduler.requestSync()
                    Result.success()
                } else {
                    Result.retry()
                }
        }
    }

    companion object {
        const val KEY_MANUAL = "manual"
    }
}

/**
 * Schedules sync with WorkManager. Normal runs wait until the phone has a
 * network and retry with exponential backoff (15 s, 30 s, 1 min, …) while the
 * server can't be reached or answers with an error.
 */
class SyncScheduler(
    private val context: Context,
    /**
     * False when the build has no server. Counts then stay queued on the
     * phone (a later build with a server sends them) and nothing is scheduled.
     */
    private val enabled: Boolean = true,
) {
    private val workManager get() = WorkManager.getInstance(context)

    /** After a count is saved, a decision is made, or the app starts. */
    fun requestSync() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE, manual = false)

    /** The "Sync now" button: try straight away, even offline, so the attempt is logged. */
    fun syncNow() = enqueue(ExistingWorkPolicy.REPLACE, manual = true)

    fun observeRunning(): Flow<Boolean> = workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME)
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
        .distinctUntilChanged()

    private fun enqueue(policy: ExistingWorkPolicy, manual: Boolean) {
        if (!enabled) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (manual) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setInputData(workDataOf(SyncWorker.KEY_MANUAL to manual))
            .build()
        workManager.enqueueUniqueWork(WORK_NAME, policy, request)
    }

    companion object {
        const val WORK_NAME = "sync-count-lines"
    }
}

/** Whether the phone has a network right now, for the "offline" notice. */
class NetworkStatus(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun isOnline(): Boolean {
        val caps = connectivity?.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun observe(): Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(isOnline())
            }
        }
        trySend(isOnline())
        connectivity?.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity?.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}
