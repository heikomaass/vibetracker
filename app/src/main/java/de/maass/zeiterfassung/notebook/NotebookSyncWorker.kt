package de.maass.zeiterfassung.notebook

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Fetches notebook messages every 15 minutes (the shortest periodic interval Android allows), but
 * only on workdays by day or while a notebook entry runs ([NotebookTracker.syncInBackground]).
 */
class NotebookSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun notebookTracker(): NotebookTracker
    }

    override suspend fun doWork(): Result {
        val tracker = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).notebookTracker()
        return if (tracker.syncInBackground()) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "notebook-sync"

        /** Starts or stops the periodic sync to match the setting. */
        fun schedule(context: Context, enabled: Boolean) {
            val workManager = WorkManager.getInstance(context)
            if (!enabled) {
                workManager.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<NotebookSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            workManager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
