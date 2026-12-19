package com.myassistant.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.myassistant.MyAssistantApplication
import com.myassistant.data.AppDatabase
import com.myassistant.data.ReminderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReminderBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) {
            Log.w(TAG, "Received $action with invalid reminderId=$reminderId")
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val repository = (appContext as? MyAssistantApplication)?.reminderRepository
            ?: ReminderRepository(appContext, AppDatabase.getInstance(appContext).reminderDao())

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_FIRE_REMINDER -> {
                        Log.i(TAG, "Firing reminder #$reminderId")
                        repository.deliverReminderIfEligible(reminderId)
                    }
                    ACTION_COMPLETE_REMINDER -> {
                        Log.i(TAG, "Completing reminder #$reminderId from notification action")
                        repository.markCompleted(reminderId, true)
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error handling $action for reminder #$reminderId", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ReminderBroadcast"
        const val ACTION_FIRE_REMINDER = "com.myassistant.action.FIRE_REMINDER"
        const val ACTION_COMPLETE_REMINDER = "com.myassistant.action.COMPLETE_REMINDER"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
    }
}
