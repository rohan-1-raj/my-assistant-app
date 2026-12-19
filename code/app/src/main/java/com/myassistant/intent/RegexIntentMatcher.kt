package com.myassistant.intent

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class RegexIntentMatcher(
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() }
) {

    fun match(rawInput: String): ParsedCommand? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val normalized = normalizeInput(trimmed)
        if (normalized.isEmpty()) return null

        // Strict Intent Isolation:
        // Priority 1 — Reminder
        if (REMIND_KEYWORD_REGEX.containsMatchIn(normalized)) {
            return parseReminder(normalized, trimmed)
        }

        // Priority 2 — Timer
        if (TIMER_KEYWORD_REGEX.containsMatchIn(normalized)) {
            return parseTimer(normalized, trimmed)
        }

        // Priority 3 — Alarm
        if (ALARM_KEYWORD_REGEX.containsMatchIn(normalized)) {
            return parseAlarm(normalized, trimmed)
        }

        // Fallback Pass (Timer -> Alarm -> Reminder)
        return parseFallback(normalized, trimmed)
    }

    private fun parseFallback(normalized: String, rawInput: String): ParsedCommand? {
        // Timer structural fallback (e.g., "countdown 5 minutes")
        if (COUNTDOWN_KEYWORD_REGEX.containsMatchIn(normalized)) {
            parseTimer(normalized, rawInput)?.let { return it }
        }
        // Alarm structural fallback (e.g., "wake at 7 am")
        if (WAKE_FALLBACK_REGEX.containsMatchIn(normalized)) {
            parseAlarm(normalized, rawInput)?.let { return it }
        }
        // Reminder structural fallback (e.g., "remember to buy milk", or explicit "in 10 minutes to call mom")
        if (REMEMBER_KEYWORD_REGEX.containsMatchIn(normalized)) {
            return parseReminder(normalized, rawInput)
        }
        val duration = extractDurationMatch(normalized)
        if (duration != null && Regex("""\b(?:to|for|about|that)\b""").containsMatchIn(duration.remaining)) {
            return parseReminder(normalized, rawInput)
        }
        return null
    }

    private fun parseTimer(normalized: String, rawInput: String): ParsedCommand? {
        val durationMatch = extractDurationMatch(normalized) ?: return null
        if (durationMatch.seconds <= 0L) return null

        val now = nowProvider()
        val targetMs = now + durationMatch.seconds * 1000L

        val cleanedLabel = cleanTitle(
            durationMatch.remaining
                .replace(Regex("""\b(?:please|can you|could you|hey assistant|my assistant)\b"""), " ")
                .replace(Regex("""\b(?:set|start|create|make|put|run|begin|add)\b"""), " ")
                .replace(Regex("""\b(?:a|an|the)?\s*(?:timers?|countdowns?)\b"""), " ")
                .replace(Regex("""\b(?:called|named|labeled)\b"""), " "),
            defaultTitle = "Timer"
        )

        return ParsedCommand(
            intent = IntentType.SET_TIMER,
            title = cleanedLabel,
            durationSeconds = durationMatch.seconds,
            targetTimestampMs = targetMs,
            rawQuery = rawInput
        )
    }

    private fun parseAlarm(normalized: String, rawInput: String): ParsedCommand {
        val now = nowProvider()

        // 1. Check relative duration first (e.g., "set an alarm for 30 minutes", "10 minute alarm")
        val durationMatch = extractDurationMatch(normalized)
        if (durationMatch != null && durationMatch.seconds > 0L) {
            val targetMs = now + durationMatch.seconds * 1000L
            val label = cleanAlarmTitle(durationMatch.remaining)
            return ParsedCommand(
                intent = IntentType.SET_ALARM,
                title = label,
                durationSeconds = durationMatch.seconds,
                targetTimestampMs = targetMs,
                rawQuery = rawInput
            )
        }

        // 2. Check day word ("tomorrow" / "today" / "tonight")
        val hasTomorrow = TOMORROW_REGEX.containsMatchIn(normalized)
        val hasTonight = TONIGHT_REGEX.containsMatchIn(normalized)
        val workingAfterDay = normalized
            .replace(TOMORROW_REGEX, " ")
            .replace(TODAY_REGEX, " ")
            .replace(TONIGHT_REGEX, " ")

        // 3. Check clock time
        val clockMatch = extractClockTimeMatch(workingAfterDay)
        val targetMs = if (clockMatch != null) {
            resolveClockTimestamp(
                now = now,
                hourRaw = clockMatch.hour,
                minute = clockMatch.minute,
                period = clockMatch.period,
                hasTomorrow = hasTomorrow,
                hasToday = !hasTomorrow && (TODAY_REGEX.containsMatchIn(normalized) || hasTonight),
                hasTonight = hasTonight
            )
        } else {
            // Bare command ("set an alarm", "alarm", "wake me up") -> next 07:00 AM
            resolveClockTimestamp(
                now = now,
                hourRaw = 7,
                minute = 0,
                period = Period.AM,
                hasTomorrow = hasTomorrow,
                hasToday = false,
                hasTonight = false
            )
        }

        val withoutClock = clockMatch?.remaining ?: workingAfterDay
        val label = cleanAlarmTitle(withoutClock)

        return ParsedCommand(
            intent = IntentType.SET_ALARM,
            title = label,
            durationSeconds = null,
            targetTimestampMs = targetMs,
            rawQuery = rawInput
        )
    }

    private fun parseReminder(normalized: String, rawInput: String): ParsedCommand {
        val now = nowProvider()
        var working = normalized

        // Step A: Relative duration (e.g., "in 10 minutes", "after an hour", "10 mins from now")
        val durationMatch = extractDurationMatch(working)
        if (durationMatch != null && durationMatch.seconds > 0L) {
            val targetMs = now + durationMatch.seconds * 1000L
            val title = cleanReminderTitle(durationMatch.remaining)
            return ParsedCommand(
                intent = IntentType.CREATE_REMINDER,
                title = title,
                durationSeconds = durationMatch.seconds,
                targetTimestampMs = targetMs,
                rawQuery = rawInput
            )
        }

        // Step B: Calendar date (e.g., "on 19 october [at 5pm]", "on october 19")
        val dateMatch = extractCalendarDateMatch(working)
        if (dateMatch != null) {
            working = dateMatch.remaining
            val clockMatch = extractClockTimeMatch(working)
            if (clockMatch != null) {
                working = clockMatch.remaining
            }
            val targetMs = resolveCalendarDateTimestamp(
                now = now,
                month = dateMatch.month,
                dayOfMonth = dateMatch.dayOfMonth,
                clock = clockMatch
            )
            val title = cleanReminderTitle(working)
            return ParsedCommand(
                intent = IntentType.CREATE_REMINDER,
                title = title,
                durationSeconds = null,
                targetTimestampMs = targetMs,
                rawQuery = rawInput
            )
        }

        // Step C: Day anchor ("today", "tonight", "tomorrow") and/or clock time
        val hasTomorrow = TOMORROW_REGEX.containsMatchIn(working)
        val hasToday = TODAY_REGEX.containsMatchIn(working)
        val hasTonight = TONIGHT_REGEX.containsMatchIn(working)

        working = working
            .replace(TOMORROW_REGEX, " ")
            .replace(TODAY_REGEX, " ")
            .replace(TONIGHT_REGEX, " ")

        val clockMatch = extractClockTimeMatch(working)
        if (clockMatch != null) {
            working = clockMatch.remaining
        }

        val targetMs = when {
            clockMatch != null -> {
                resolveClockTimestamp(
                    now = now,
                    hourRaw = clockMatch.hour,
                    minute = clockMatch.minute,
                    period = clockMatch.period,
                    hasTomorrow = hasTomorrow,
                    hasToday = hasToday || hasTonight,
                    hasTonight = hasTonight
                )
            }
            hasTomorrow -> {
                // Default 09:00 tomorrow
                calendarAt(now).apply {
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 9)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
            hasToday || hasTonight -> {
                // Default 18:00 today, or now + 1 hour capped at 23:59 if 18:00 has passed
                val cal18 = calendarAt(now).apply {
                    set(Calendar.HOUR_OF_DAY, 18)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (cal18.timeInMillis > now) {
                    cal18.timeInMillis
                } else {
                    val endOfDay = calendarAt(now).apply {
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    minOf(now + 3600_000L, endOfDay)
                }
            }
            else -> {
                // General reminders without date/time default to now + 1 hour
                now + 3600_000L
            }
        }

        val title = cleanReminderTitle(working)
        return ParsedCommand(
            intent = IntentType.CREATE_REMINDER,
            title = title,
            durationSeconds = null,
            targetTimestampMs = targetMs,
            rawQuery = rawInput
        )
    }

    private fun resolveClockTimestamp(
        now: Long,
        hourRaw: Int,
        minute: Int,
        period: Period?,
        hasTomorrow: Boolean,
        hasToday: Boolean,
        hasTonight: Boolean
    ): Long {
        val cal = calendarAt(now)
        if (hasTomorrow) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val resolvedHour24 = when {
            period == Period.AM -> if (hourRaw == 12) 0 else hourRaw
            period == Period.PM -> if (hourRaw == 12) 12 else hourRaw + 12
            hourRaw > 12 -> hourRaw
            hasTonight && hourRaw in 1..11 -> hourRaw + 12
            else -> hourRaw
        }

        cal.set(Calendar.HOUR_OF_DAY, resolvedHour24.coerceIn(0, 23))
        cal.set(Calendar.MINUTE, minute.coerceIn(0, 59))
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        if (!hasTomorrow && period == null && hourRaw in 1..11 && cal.timeInMillis <= now) {
            // If AM hour already passed today, promote to PM today if still in the future
            val pmCal = (cal.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, hourRaw + 12)
            }
            if (pmCal.timeInMillis > now) {
                return pmCal.timeInMillis
            }
        }

        if (!hasTomorrow && !hasToday && cal.timeInMillis <= now) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        return cal.timeInMillis
    }

    private fun resolveCalendarDateTimestamp(
        now: Long,
        month: Int,
        dayOfMonth: Int,
        clock: ClockMatch?
    ): Long {
        val cal = calendarAt(now)
        val hour24: Int
        val minute: Int
        if (clock != null) {
            hour24 = when {
                clock.period == Period.AM -> if (clock.hour == 12) 0 else clock.hour
                clock.period == Period.PM -> if (clock.hour == 12) 12 else clock.hour + 12
                else -> clock.hour
            }.coerceIn(0, 23)
            minute = clock.minute.coerceIn(0, 59)
        } else {
            hour24 = 9
            minute = 0
        }

        cal.set(Calendar.MONTH, month)
        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth.coerceIn(1, cal.getActualMaximum(Calendar.DAY_OF_MONTH)))
        cal.set(Calendar.HOUR_OF_DAY, hour24)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        if (cal.timeInMillis <= now) {
            cal.add(Calendar.YEAR, 1)
            cal.set(Calendar.DAY_OF_MONTH, dayOfMonth.coerceIn(1, cal.getActualMaximum(Calendar.DAY_OF_MONTH)))
        }
        return cal.timeInMillis
    }

    private fun calendarAt(epochMs: Long): Calendar =
        Calendar.getInstance(timeZoneProvider(), Locale.ENGLISH).apply {
            timeInMillis = epochMs
        }

    // --- Duration extraction ---

    private data class DurationMatch(val seconds: Long, val remaining: String)

    private fun extractDurationMatch(input: String): DurationMatch? {
        // 1. "an hour and a half" / "1 hour and a half" / "one and a half hours"
        HOUR_AND_HALF_REGEX.find(input)?.let { match ->
            val remaining = removeRange(input, match.range)
            return DurationMatch(5400L, remaining)
        }
        // 2. "half an hour" / "half hour"
        HALF_HOUR_REGEX.find(input)?.let { match ->
            val remaining = removeRange(input, match.range)
            return DurationMatch(1800L, remaining)
        }
        // 3. "half a minute"
        HALF_MINUTE_REGEX.find(input)?.let { match ->
            val remaining = removeRange(input, match.range)
            return DurationMatch(30L, remaining)
        }
        // 4. Compound duration: optional lead-in ("in", "after", "for") + units + optional "from now"
        COMPOUND_DURATION_REGEX.find(input)?.let { match ->
            val body = match.groupValues[1]
            var totalSeconds = 0L
            UNIT_PART_REGEX.findAll(body).forEach { part ->
                val rawNum = part.groupValues[1]
                val num = when (rawNum) {
                    "a", "an" -> 1.0
                    else -> rawNum.toDoubleOrNull() ?: 0.0
                }
                val unit = part.groupValues[2]
                val multiplier = when {
                    unit.startsWith("h") -> 3600.0
                    unit.startsWith("m") -> 60.0
                    unit.startsWith("s") -> 1.0
                    else -> 0.0
                }
                totalSeconds += Math.round(num * multiplier)
            }
            if (totalSeconds > 0L) {
                val remaining = removeRange(input, match.range)
                return DurationMatch(totalSeconds, remaining)
            }
        }
        return null
    }

    // --- Clock Time extraction ---

    private enum class Period { AM, PM }
    private data class ClockMatch(val hour: Int, val minute: Int, val period: Period?, val remaining: String)

    private fun extractClockTimeMatch(input: String): ClockMatch? {
        val match = CLOCK_TIME_REGEX.find(input) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minuteStr = match.groupValues[2]
        val minute = if (minuteStr.isNotEmpty()) minuteStr.toIntOrNull() ?: return null else 0
        val periodStr = match.groupValues[3]
        val period = when (periodStr) {
            "am" -> Period.AM
            "pm" -> Period.PM
            else -> null
        }

        if (minute !in 0..59) return null
        if (period != null && hour !in 1..12) return null
        if (period == null && hour !in 0..23) return null

        // Reject if bare number with no preposition, no minute, and no am/pm/oclock
        val hasPreposition = match.value.trim().startsWith("at ") || match.value.trim().startsWith("for ")
        val hasOclock = match.value.contains("oclock")
        if (period == null && minuteStr.isEmpty() && !hasPreposition && !hasOclock) {
            return null
        }

        val remaining = removeRange(input, match.range)
        return ClockMatch(hour, minute, period, remaining)
    }

    // --- Calendar Date extraction ---

    private data class DateMatch(val month: Int, val dayOfMonth: Int, val remaining: String)

    private fun extractCalendarDateMatch(input: String): DateMatch? {
        DAY_MONTH_REGEX.find(input)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return@let
            val month = MONTH_MAP[match.groupValues[2]] ?: return@let
            if (day in 1..31) {
                return DateMatch(month, day, removeRange(input, match.range))
            }
        }
        MONTH_DAY_REGEX.find(input)?.let { match ->
            val month = MONTH_MAP[match.groupValues[1]] ?: return@let
            val day = match.groupValues[2].toIntOrNull() ?: return@let
            if (day in 1..31) {
                return DateMatch(month, day, removeRange(input, match.range))
            }
        }
        return null
    }

    // --- Title cleanup ---

    private fun cleanReminderTitle(remaining: String): String {
        var text = remaining
            .replace(Regex("""\b(?:please|can you|could you|hey assistant|my assistant)\b"""), " ")
            .replace(Regex("""\b(?:set|create|add|make)\s+(?:a|an)?\s*reminders?\b"""), " ")
            .replace(Regex("""\bremind\s+me\b"""), " ")
            .replace(Regex("""\bremember\b"""), " ")
            .replace(Regex("""\breminders?\b"""), " ")
            .replace(Regex("""\bremind\b"""), " ")
        return cleanTitle(text, defaultTitle = "Reminder")
    }

    private fun cleanAlarmTitle(remaining: String): String {
        val text = remaining
            .replace(Regex("""\b(?:please|can you|could you|hey assistant|my assistant)\b"""), " ")
            .replace(Regex("""\b(?:set|create|add|make|put|turn on)\b"""), " ")
            .replace(Regex("""\b(?:an?|the)?\s*alarms?\b"""), " ")
            .replace(Regex("""\bwake\s+me\s+up\b"""), " ")
            .replace(Regex("""\bwake\s+up\b"""), " ")
            .replace(Regex("""\bwake\s+me\b"""), " ")
            .replace(Regex("""\bwake\b"""), " ")
            .replace(Regex("""\b(?:called|named|labeled)\b"""), " ")
        return cleanTitle(text, defaultTitle = "Alarm")
    }

    private fun cleanTitle(raw: String, defaultTitle: String): String {
        var text = raw.replace(Regex("""\s+"""), " ").trim()

        // Iteratively strip leading lead-in prepositions and articles/connectors
        val leadingRegex = Regex("""^(?:to|that|for|about|on|at|in|after|of)\b\s*""")
        val trailingRegex = Regex("""\s*\b(?:today|tomorrow|tonight|to|that|for|about|on|at|in|after)\b$""")

        var prev: String
        do {
            prev = text
            text = text.replace(leadingRegex, "").replace(trailingRegex, "").trim()
        } while (text != prev)

        text = text.trim(' ', ',', '.', '?', '!', ':', ';', '-', '"', '\'')
        if (text.isEmpty()) return defaultTitle

        return text.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ENGLISH) else ch.toString()
        }
    }

    private fun removeRange(text: String, range: IntRange): String {
        val before = text.substring(0, range.first)
        val after = text.substring(range.last + 1)
        return "$before $after".replace(Regex("""\s+"""), " ").trim()
    }

    // --- Input normalization ---

    internal fun normalizeInput(raw: String): String {
        var s = raw.lowercase(Locale.ENGLISH)
            .replace(Regex("""\ba\.\s*m\.?"""), "am")
            .replace(Regex("""\bp\.\s*m\.?"""), "pm")
            .replace(Regex("""(\d+)\s*o'?clock\b"""), "$1 oclock")
            .replace(Regex("""[?!.,;]+$"""), "")
            .replace(Regex("""[,?!;]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        s = replaceSpelledNumbers(s)
        return s.replace(Regex("""\s+"""), " ").trim()
    }

    private fun replaceSpelledNumbers(input: String): String {
        var result = input

        // Compound tens + units (e.g., "forty five", "forty-five", "twenty one")
        result = COMPOUND_NUMBER_WORD_REGEX.replace(result) { match ->
            val tens = TENS_WORDS[match.groupValues[1]] ?: 0
            val ones = ONES_WORDS[match.groupValues[2]] ?: 0
            (tens + ones).toString()
        }

        // Single number words
        result = SINGLE_NUMBER_WORD_REGEX.replace(result) { match ->
            ALL_NUMBER_WORDS[match.groupValues[1]]?.toString() ?: match.value
        }

        return result
    }

    companion object {
        private val REMIND_KEYWORD_REGEX = Regex("""\breminds?\b|\breminders?\b""")
        private val TIMER_KEYWORD_REGEX = Regex("""\btimers?\b""")
        private val ALARM_KEYWORD_REGEX = Regex("""\balarms?\b|\bwake\s+me(?:\s+up)?\b|\bwake\s+up\b""")
        private val COUNTDOWN_KEYWORD_REGEX = Regex("""\bcountdowns?\b""")
        private val WAKE_FALLBACK_REGEX = Regex("""\bwake\b""")
        private val REMEMBER_KEYWORD_REGEX = Regex("""\bremember\b""")

        private val TOMORROW_REGEX = Regex("""\btomorrow\b""")
        private val TODAY_REGEX = Regex("""\btoday\b""")
        private val TONIGHT_REGEX = Regex("""\btonight\b""")

        private val HOUR_AND_HALF_REGEX = Regex(
            """\b(?:(?:in|after|for)\s+)?(?:an?|1|one)\s+(?:hours?|hrs?)\s+and\s+(?:a\s+)?half(?:\s+from\s+now)?\b|\b(?:(?:in|after|for)\s+)?(?:an?|1|one)\s+and\s+a\s+half\s+(?:hours?|hrs?)(?:\s+from\s+now)?\b"""
        )
        private val HALF_HOUR_REGEX = Regex(
            """\b(?:(?:in|after|for)\s+)?half\s+(?:an?\s+)?(?:hour|hr)(?:\s+from\s+now)?\b"""
        )
        private val HALF_MINUTE_REGEX = Regex(
            """\b(?:(?:in|after|for)\s+)?half\s+(?:a\s+)?(?:minute|min)(?:\s+from\s+now)?\b"""
        )

        private const val UNIT_TOKEN = """(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)"""
        private const val NUM_OR_ARTICLE = """(?:\d+(?:\.\d+)?|a|an)"""

        private val UNIT_PART_REGEX = Regex("""\b($NUM_OR_ARTICLE)\s+($UNIT_TOKEN)\b""")
        private val COMPOUND_DURATION_REGEX = Regex(
            """(?:^|\b)(?:(?:in|after|for)\s+)?((?:$NUM_OR_ARTICLE\s+$UNIT_TOKEN)(?:\s*(?:and\s+)?$NUM_OR_ARTICLE\s+$UNIT_TOKEN)*)(?:\s+from\s+now)?\b"""
        )

        private val CLOCK_TIME_REGEX = Regex(
            """(?:^|\b)(?:(?:at|for)\s+)?(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|oclock)?(?=\s|$)(?!\s*(?:$UNIT_TOKEN)\b)"""
        )

        private const val MONTH_NAMES =
            """january|jan|february|feb|march|mar|april|apr|may|june|jun|july|jul|august|aug|september|sep|sept|october|oct|november|nov|december|dec"""

        private val DAY_MONTH_REGEX = Regex(
            """\b(?:on\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?($MONTH_NAMES)\b"""
        )
        private val MONTH_DAY_REGEX = Regex(
            """\b(?:on\s+)?($MONTH_NAMES)\s+(\d{1,2})(?:st|nd|rd|th)?\b"""
        )

        private val MONTH_MAP = mapOf(
            "january" to Calendar.JANUARY, "jan" to Calendar.JANUARY,
            "february" to Calendar.FEBRUARY, "feb" to Calendar.FEBRUARY,
            "march" to Calendar.MARCH, "mar" to Calendar.MARCH,
            "april" to Calendar.APRIL, "apr" to Calendar.APRIL,
            "may" to Calendar.MAY,
            "june" to Calendar.JUNE, "jun" to Calendar.JUNE,
            "july" to Calendar.JULY, "jul" to Calendar.JULY,
            "august" to Calendar.AUGUST, "aug" to Calendar.AUGUST,
            "september" to Calendar.SEPTEMBER, "sep" to Calendar.SEPTEMBER, "sept" to Calendar.SEPTEMBER,
            "october" to Calendar.OCTOBER, "oct" to Calendar.OCTOBER,
            "november" to Calendar.NOVEMBER, "nov" to Calendar.NOVEMBER,
            "december" to Calendar.DECEMBER, "dec" to Calendar.DECEMBER
        )

        private val ONES_WORDS = mapOf(
            "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
            "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9
        )

        private val TEENS_WORDS = mapOf(
            "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
            "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19
        )

        private val TENS_WORDS = mapOf(
            "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
            "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
        )

        private val ALL_NUMBER_WORDS = ONES_WORDS + TEENS_WORDS + TENS_WORDS

        private val COMPOUND_NUMBER_WORD_REGEX = Regex(
            """\b(${TENS_WORDS.keys.joinToString("|")})[\s-]+(${ONES_WORDS.keys.joinToString("|")})\b"""
        )

        private val SINGLE_NUMBER_WORD_REGEX = Regex(
            """\b(${ALL_NUMBER_WORDS.keys.joinToString("|")})\b"""
        )
    }
}
