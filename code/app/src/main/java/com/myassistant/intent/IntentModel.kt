package com.myassistant.intent

enum class IntentType {
    SET_TIMER,
    SET_ALARM,
    CREATE_REMINDER,
    UNKNOWN
}

enum class ItemType {
    REMINDER,
    ALARM,
    TIMER
}

data class ParsedCommand(
    val intent: IntentType,
    val title: String,
    val durationSeconds: Long? = null,
    val targetTimestampMs: Long? = null,
    val rawQuery: String
)

data class CommandResult(
    val isSuccess: Boolean,
    val message: String,
    val command: ParsedCommand?,
    val actionType: IntentType = command?.intent ?: IntentType.UNKNOWN
)
