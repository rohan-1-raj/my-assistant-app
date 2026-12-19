package com.myassistant.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.R
import com.myassistant.MainActivity
import com.myassistant.intent.ItemType
import com.myassistant.receiver.ReminderBroadcastReceiver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class DeliveryHealthState(
    val notificationsBlocked: Boolean = false,
    val exactAlarmsUnavailable: Boolean = false,
    val batteryOptimized: Boolean = false
) {
    val hasIssues: Boolean
        get() = notificationsBlocked || exactAlarmsUnavailable || batteryOptimized
}

class ReminderRepository(
    private val context: Context,
    private val dao: ReminderDao,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val reconcileMutex = Mutex()

    private val _exactAlarmFallbackRaised = MutableStateFlow(false)
    private val _healthState = MutableStateFlow(DeliveryHealthState())
    val healthState: StateFlow<DeliveryHealthState> = _healthState.asStateFlow()

    val allItems: Flow<List<ReminderEntity>> = dao.getAllReminders()

    init {
        ensureNotificationChannel()
        refreshHealthState()
    }

    fun refreshHealthState() {
        val notificationsBlocked = !areNotificationsDeliverable()
        val exactUnavailable = !canScheduleExactAlarms() || _exactAlarmFallbackRaised.value
        val batteryOptimized = isBatteryOptimizationActive()
        _healthState.value = DeliveryHealthState(
            notificationsBlocked = notificationsBlocked,
            exactAlarmsUnavailable = exactUnavailable,
            batteryOptimized = batteryOptimized
        )
    }

    suspend fun createReminder(title: String, triggerTimeMs: Long): ReminderEntity {
        val entity = ReminderEntity(
            title = title,
            itemType = ItemType.REMINDER,
            triggerTimeMs = triggerTimeMs,
            isCompleted = false,
            notifiedAtMs = null,
            createdAtMs = nowProvider()
        )
        val id = dao.insert(entity)
        val saved = entity.copy(id = id)
        scheduleReminderAlarm(saved)
        refreshHealthState()
        return saved
    }

    suspend fun recordClockAction(
        title: String,
        itemType: ItemType,
        triggerTimeMs: Long
    ): ReminderEntity {
        require(itemType == ItemType.ALARM || itemType == ItemType.TIMER) {
            "recordClockAction only supports ALARM or TIMER"
        }
        val entity = ReminderEntity(
            title = title,
            itemType = itemType,
            triggerTimeMs = triggerTimeMs,
            isCompleted = false,
            notifiedAtMs = null,
            createdAtMs = nowProvider()
        )
        val id = dao.insert(entity)
        Log.i(TAG, "Recorded ${itemType.name} #$id ('$title') at $triggerTimeMs (Clock app handles alert)")
        return entity.copy(id = id)
    }

    suspend fun markCompleted(id: Long, completed: Boolean) {
        val item = dao.getReminderById(id) ?: return
        dao.setCompleted(id, completed)
        if (item.itemType == ItemType.REMINDER) {
            if (completed) {
                cancelReminderAlarm(id)
                notificationManager.cancel(id.toInt())
                Log.i(TAG, "Completed reminder #$id; cancelled pending alarm & notification")
            } else if (item.notifiedAtMs == null && item.triggerTimeMs > nowProvider()) {
                scheduleReminderAlarm(item.copy(isCompleted = false))
            }
        } else {
            Log.i(TAG, "Marked ${item.itemType.name} #$id completed=$completed (record only)")
        }
    }

    suspend fun deleteItem(id: Long) {
        val item = dao.getReminderById(id)
        if (item?.itemType == ItemType.REMINDER) {
            cancelReminderAlarm(id)
            notificationManager.cancel(id.toInt())
            Log.i(TAG, "Deleted reminder #$id; cancelled pending alarm & notification")
        } else {
            Log.i(TAG, "Deleted ${item?.itemType?.name ?: "ITEM"} #$id (record only)")
        }
        dao.deleteById(id)
    }

    suspend fun deleteCompleted() {
        dao.deleteCompleted()
        Log.i(TAG, "Cleared all completed items")
    }

    suspend fun deliverReminderIfEligible(reminderId: Long) {
        reconcileMutex.withLock {
            deliverReminderInternal(reminderId)
        }
    }

    suspend fun reconcile() {
        reconcileMutex.withLock {
            val now = nowProvider()
            val pending = dao.getPendingReminders()
            Log.d(TAG, "Reconciling ${pending.size} pending reminder(s)")
            for (reminder in pending) {
                if (reminder.triggerTimeMs > now) {
                    scheduleReminderAlarm(reminder)
                } else {
                    Log.i(TAG, "Reminder #${reminder.id} missed/due at ${reminder.triggerTimeMs}; delivering now")
                    deliverReminderInternal(reminder.id)
                }
            }
            refreshHealthState()
        }
    }

    private suspend fun deliverReminderInternal(reminderId: Long) {
        val reminder = dao.getReminderById(reminderId)
        if (reminder == null) {
            Log.w(TAG, "Skip fire #$reminderId: reminder not found")
            return
        }
        if (reminder.itemType != ItemType.REMINDER) {
            Log.w(TAG, "Skip fire #$reminderId: itemType is ${reminder.itemType}")
            return
        }
        if (reminder.isCompleted) {
            Log.i(TAG, "Skip fire #$reminderId: already completed")
            return
        }
        if (reminder.notifiedAtMs != null) {
            Log.i(TAG, "Skip fire #$reminderId: already notified at ${reminder.notifiedAtMs}")
            return
        }

        ensureNotificationChannel()
        if (!areNotificationsDeliverable()) {
            Log.w(TAG, "Skip fire #$reminderId: notifications blocked by user/channel")
            refreshHealthState()
            return
        }

        postReminderNotification(reminder)
        val deliveredAt = nowProvider()
        dao.setNotified(reminder.id, deliveredAt)
        Log.i(TAG, "Posted notification for reminder #${reminder.id} ('${reminder.title}') at $deliveredAt")
        refreshHealthState()
    }

    internal fun scheduleReminderAlarm(reminder: ReminderEntity) {
        val pendingIntent = buildAlarmPendingIntent(reminder.id)
        val triggerAt = reminder.triggerTimeMs
        val canExact = canScheduleExactAlarms()
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
                _exactAlarmFallbackRaised.value = false
                Log.i(TAG, "Scheduled exact alarm for reminder #${reminder.id} at $triggerAt")
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
                _exactAlarmFallbackRaised.value = true
                Log.w(TAG, "Exact alarm unavailable; scheduled inexact alarm for reminder #${reminder.id} at $triggerAt")
            }
        } catch (se: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            _exactAlarmFallbackRaised.value = true
            Log.w(TAG, "SecurityException on exact alarm for #${reminder.id}; fell back to set()", se)
        }
    }

    private fun cancelReminderAlarm(reminderId: Long) {
        val pendingIntent = buildAlarmPendingIntent(reminderId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun buildAlarmPendingIntent(reminderId: Long): PendingIntent {
        val intent = Intent(appContext, ReminderBroadcastReceiver::class.java).apply {
            action = ReminderBroadcastReceiver.ACTION_FIRE_REMINDER
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postReminderNotification(reminder: ReminderEntity) {
        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            appContext,
            reminder.id.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(appContext, ReminderBroadcastReceiver::class.java).apply {
            action = ReminderBroadcastReceiver.ACTION_COMPLETE_REMINDER
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, reminder.id)
        }
        val donePendingIntent = PendingIntent.getBroadcast(
            appContext,
            (reminder.id + COMPLETE_REQUEST_OFFSET).toInt(),
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.title)
            .setContentText(appContext.getString(R.string.app_name))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setSound(defaultSound)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                appContext.getString(R.string.notification_action_done),
                donePendingIntent
            )
            .build()

        notificationManager.notify(reminder.id.toInt(), notification)
    }

    fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    appContext.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = appContext.getString(R.string.notification_channel_desc)
                    enableVibration(true)
                    setSound(soundUri, audioAttrs)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    fun areNotificationsDeliverable(): Boolean {
        if (!NotificationManagerCompat.from(appContext).areNotificationsEnabled()) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = notificationManager.getNotificationChannel(CHANNEL_ID)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                return false
            }
        }
        return true
    }

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun isBatteryOptimizationActive(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return !pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    companion object {
        private const val TAG = "ReminderRepository"
        const val CHANNEL_ID = "my_assistant_reminders_channel"
        private const val COMPLETE_REQUEST_OFFSET = 1_000_000L
    }
}
