package com.repdayrise.app.data.hevy

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.repdayrise.app.container
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Keeps widgets and the watch up to date on days the app isn't opened. Opening the app syncs by itself. */
class HevyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (applicationContext.container.hevy.sync()) {
        HevyProblem.OFFLINE, HevyProblem.RATE_LIMITED, HevyProblem.HEVY_DOWN -> if (runAttemptCount < 2) Result.retry() else Result.success()
        else -> Result.success()
    }

    companion object {
        private const val NAME = "hevy_sync"

        fun schedule(context: Context): HevyBackground = object : HevyBackground {
            override fun start() {
                val request = PeriodicWorkRequestBuilder<HevyWorker>(6, TimeUnit.HOURS)
                    // Hevy asks scheduled syncs to pick a random minute rather than all arriving on the hour.
                    .setInitialDelay(Random.nextLong(5 * 60, 6 * 60), TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            }

            override fun stop() {
                WorkManager.getInstance(context).cancelUniqueWork(NAME)
            }
        }
    }
}
