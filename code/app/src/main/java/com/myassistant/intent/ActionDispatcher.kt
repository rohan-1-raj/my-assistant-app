package com.myassistant.intent

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.util.Log
import com.myassistant.data.ReminderRepository
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class ActionDispatcher(
    private val context: Context,
    private val repository: ReminderRepository
) {
    private val appContext = context.applicationContext

    suspend fun dispatch(command: ParsedCommand?, rawQuery: String): CommandResult {
        if (command == null || command.intent == IntentType.UNKNOWN) {
            return CommandResult(
                isSuccess = false,
                message = "Could not match a reminder, alarm, or timer in \"$rawQuery\".",
                command = null,
                actionType = IntentType.UNKNOWN
            )
        }

        return when (command.intent) {
            IntentType.CREATE_REMINDER -> handleReminder(command)
            IntentType.SET_ALARM -> handleAlarm(command)
            IntentType.SET_TIMER -> handleTimer(command)
            IntentType.UNKNOWN -> CommandResult(
                isSuccess = false,
                message = "Could not recognize command.",
                command = null,
                actionType = IntentType.UNKNOWN
            )
        }
    }

    private suspend fun handleReminder(command: ParsedCommand): CommandResult {
        val triggerMs = command.targetTimestampMs ?: (System.currentTimeMillis() + 3_600_000L)
        repository.createReminder(command.title, triggerMs)
        val formattedTime = formatTriggerTime(triggerMs)
        return CommandResult(
            isSuccess = true,
            message = "Reminder set for $formattedTime: ${command.title}",
            command = command.copy(targetTimestampMs = triggerMs),
            actionType = IntentType.CREATE_REMINDER
        )
    }

    private suspend fun handleAlarm(command: ParsedCommand): CommandResult {
        val triggerMs = command.targetTimestampMs ?: (System.currentTimeMillis() + 60_000L)
        val cal = Calendar.getInstance().apply { timeInMillis = triggerMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val label = command.title.takeIf { it.isNotBlank() && it != "Alarm" } ?: "My Assistant Alarm"

        val skipUiIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val interactiveIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launched = launchClockIntent(skipUiIntent, interactiveIntent)
        if (!launched) {
            return CommandResult(
                isSuccess = false,
                message = "No Clock app available to set an alarm.",
                command = command,
                actionType = IntentType.SET_ALARM
            )
        }

        repository.recordClockAction(
            title = if (command.title == "Alarm") "Alarm (${formatClockOnly(triggerMs)})" else command.title,
            itemType = ItemType.ALARM,
            triggerTimeMs = triggerMs
        )

        val formattedTime = formatTriggerTime(triggerMs)
        return CommandResult(
            isSuccess = true,
            message = "Alarm set in Clock for $formattedTime",
            command = command.copy(targetTimestampMs = triggerMs),
            actionType = IntentType.SET_ALARM
        )
    }

    private suspend fun handleTimer(command: ParsedCommand): CommandResult {
        val durationSec = (command.durationSeconds ?: 0L).coerceAtLeast(1L)
        val triggerMs = command.targetTimestampMs ?: (System.currentTimeMillis() + durationSec * 1000L)
        val label = command.title.takeIf { it.isNotBlank() && it != "Timer" } ?: "My Assistant Timer"

        val skipUiIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, durationSec.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val interactiveIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, durationSec.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launched = launchClockIntent(skipUiIntent, interactiveIntent)
        if (!launched) {
            return CommandResult(
                isSuccess = false,
                message = "No Clock app available to start a timer.",
                command = command,
                actionType = IntentType.SET_TIMER
            )
        }

        val formattedDuration = formatDuration(durationSec)
        repository.recordClockAction(
            title = if (command.title == "Timer") "$formattedDuration timer" else command.title,
            itemType = ItemType.TIMER,
            triggerTimeMs = triggerMs
        )

        return CommandResult(
            isSuccess = true,
            message = "Timer started in Clock for $formattedDuration",
            command = command.copy(targetTimestampMs = triggerMs),
            actionType = IntentType.SET_TIMER
        )
    }

    private fun launchClockIntent(primary: Intent, fallback: Intent): Boolean {
        val pm = appContext.packageManager
        try {
            if (primary.resolveActivity(pm) != null) {
                appContext.startActivity(primary)
                return true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Primary Clock intent failed; trying interactive fallback", e)
        }

        return try {
            if (fallback.resolveActivity(pm) != null) {
                appContext.startActivity(fallback)
                true
            } else {
                Log.w(TAG, "No activity resolved for Clock intent ${fallback.action}")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Fallback Clock intent failed", e)
            false
        }
    }

    private fun formatTriggerTime(epochMs: Long): String {
        val targetCal = Calendar.getInstance().apply { timeInMillis = epochMs }
        val todayCal = Calendar.getInstance()
        val isToday = targetCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
            targetCal.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR)

        val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
        return if (isToday) {
            "Today at $timeStr"
        } else {
            val dateStr = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(epochMs))
            "$dateStr at $timeStr"
        }
    }

    private fun formatClockOnly(epochMs: Long): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))

    private fun formatDuration(totalSeconds: Long): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return buildList {
            if (hours > 0) add("$hours hr" + if (hours > 1) "s" else "")
            if (minutes > 0) add("$minutes min" + if (minutes > 1) "s" else "")
            if (seconds > 0 || isEmpty()) add("$seconds sec" + if (seconds != 1L) "s" else "")
        }.joinToString(" ")
    }

    companion object {
        private const val TAG = "ActionDispatcher"
    }
}
