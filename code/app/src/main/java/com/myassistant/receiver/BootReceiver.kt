package com.myassistant.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.myassistant.MyAssistantApplication
import com.myassistant.data.AppDatabase
import com.myassistant.data.ReminderReconcileWorker
import com.myassistant.data.ReminderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val repository = (appContext as? MyAssistantApplication)?.reminderRepository
            ?: ReminderRepository(appContext, AppDatabase.getInstance(appContext).reminderDao())

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                Log.i(TAG, "Reconciling reminders after $action")
                repository.reconcile()
                ReminderReconcileWorker.enqueuePeriodic(appContext)
            } catch (t: Throwable) {
                Log.e(TAG, "Boot reconciliation failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}
