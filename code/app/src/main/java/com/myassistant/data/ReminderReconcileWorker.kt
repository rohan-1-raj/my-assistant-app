package com.myassistant.data

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.myassistant.MyAssistantApplication
import java.util.concurrent.TimeUnit

class ReminderReconcileWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val app = applicationContext as? MyAssistantApplication
            if (app != null) {
                app.reminderRepository.reconcile()
            } else {
                val dao = AppDatabase.getInstance(applicationContext).reminderDao()
                ReminderRepository(applicationContext, dao).reconcile()
            }
            Result.success()
        } catch (t: Throwable) {
            Log.e(TAG, "Periodic reminder reconciliation failed", t)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "ReminderReconcileWorker"
        private const val WORK_NAME = "my_assistant_reminder_reconcile"

        fun enqueuePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderReconcileWorker>(
                15, TimeUnit.MINUTES
            ).build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
