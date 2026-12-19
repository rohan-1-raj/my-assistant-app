package com.myassistant.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class RegexIntentMatcherTest {

    private val tz = TimeZone.getTimeZone("UTC")

    private fun fixedNow(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(tz, Locale.ENGLISH).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun matcherAt(year: Int = 2026, month: Int = Calendar.DECEMBER, day: Int = 15, hour: Int = 10, minute: Int = 0): Pair<RegexIntentMatcher, Long> {
        val now = fixedNow(year, month, day, hour, minute)
        return RegexIntentMatcher(nowProvider = { now }, timeZoneProvider = { tz }) to now
    }

    @Test
    fun `phrasing variants - relative reminders and order independence`() {
        val (matcher, now) = matcherAt()

        val cases = listOf(
            "Remind me in 10 minutes to call mom" to ("Call mom" to now + 600_000L),
            "Remind me to call mom in 10 minutes" to ("Call mom" to now + 600_000L),
            "Remind me after 10 minutes for the meeting" to ("The meeting" to now + 600_000L),
            "Remind me for the meeting after 10 minutes" to ("The meeting" to now + 600_000L),
            "Remind me about the meeting in an hour" to ("The meeting" to now + 3_600_000L),
            "Remind me in 2 hours" to ("Reminder" to now + 7_200_000L),
            "Remind me to drink water" to ("Drink water" to now + 3_600_000L),
            "Remind me in half an hour to stretch" to ("Stretch" to now + 1_800_000L),
            "Remind me in forty five mins to take break" to ("Take break" to now + 2_700_000L),
            "Remind me ten minutes from now to check oven" to ("Check oven" to now + 600_000L)
        )

        cases.forEach { (utterance, expected) ->
            val parsed = matcher.match(utterance)
            assertNotNull("Expected match for: $utterance", parsed)
            assertEquals("Intent mismatch for: $utterance", IntentType.CREATE_REMINDER, parsed!!.intent)
            assertEquals("Title mismatch for: $utterance", expected.first, parsed.title)
            assertEquals("Timestamp mismatch for: $utterance", expected.second, parsed.targetTimestampMs)
        }
    }

    @Test
    fun `phrasing variants - tomorrow, today, and calendar dates`() {
        val (matcher, _) = matcherAt(2026, Calendar.DECEMBER, 15, 10, 0)

        val tomorrow1 = matcher.match("Remind me tomorrow at 5 pm to submit report")!!
        assertEquals(IntentType.CREATE_REMINDER, tomorrow1.intent)
        assertEquals("Submit report", tomorrow1.title)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 17, 0), tomorrow1.targetTimestampMs)

        val tomorrow2 = matcher.match("Remind me to submit report tomorrow at 5 pm")!!
        assertEquals(IntentType.CREATE_REMINDER, tomorrow2.intent)
        assertEquals("Submit report", tomorrow2.title)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 17, 0), tomorrow2.targetTimestampMs)

        val todayMilk = matcher.match("Remind me today to buy milk")!!
        assertEquals(IntentType.CREATE_REMINDER, todayMilk.intent)
        assertEquals("Buy milk", todayMilk.title)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 15, 18, 0), todayMilk.targetTimestampMs)

        val octPast = matcher.match("Remind me on 19 october at 5pm to pay rent")!!
        assertEquals(IntentType.CREATE_REMINDER, octPast.intent)
        assertEquals("Pay rent", octPast.title)
        assertEquals(fixedNow(2027, Calendar.OCTOBER, 19, 17, 0), octPast.targetTimestampMs)

        // Late evening today fallback: after 18:00, uses now + 1 h capped at 23:59
        val (lateMatcher, _) = matcherAt(2026, Calendar.DECEMBER, 15, 23, 30)
        val lateToday = lateMatcher.match("Remind me today to buy milk")!!
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 15, 23, 59), lateToday.targetTimestampMs)

        // Today AM hour already passed -> promotes to PM today
        val (afternoonMatcher, _) = matcherAt(2026, Calendar.DECEMBER, 15, 14, 0)
        val todayAt5 = afternoonMatcher.match("Remind me today at 5 to leave")!!
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 15, 17, 0), todayAt5.targetTimestampMs)
    }

    @Test
    fun `phrasing variants - alarms and duration disambiguation`() {
        val (matcher, now) = matcherAt(2026, Calendar.DECEMBER, 15, 10, 0)

        val alarm7am = matcher.match("Set an alarm for 7 am")!!
        assertEquals(IntentType.SET_ALARM, alarm7am.intent)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 7, 0), alarm7am.targetTimestampMs)

        val alarm730 = matcher.match("Alarm 7.30 am")!!
        assertEquals(IntentType.SET_ALARM, alarm730.intent)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 7, 30), alarm730.targetTimestampMs)

        val alarmPrefix = matcher.match("7 am alarm")!!
        assertEquals(IntentType.SET_ALARM, alarmPrefix.intent)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 7, 0), alarmPrefix.targetTimestampMs)

        val wakeTomorrow = matcher.match("Wake me up at 6 am tomorrow")!!
        assertEquals(IntentType.SET_ALARM, wakeTomorrow.intent)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 6, 0), wakeTomorrow.targetTimestampMs)

        val wakeDefault = matcher.match("Wake me up")!!
        assertEquals(IntentType.SET_ALARM, wakeDefault.intent)
        assertEquals(fixedNow(2026, Calendar.DECEMBER, 16, 7, 0), wakeDefault.targetTimestampMs)

        val alarmDuration = matcher.match("Set an alarm for 30 minutes")!!
        assertEquals(IntentType.SET_ALARM, alarmDuration.intent)
        assertEquals(1800L, alarmDuration.durationSeconds)
        assertEquals(now + 1_800_000L, alarmDuration.targetTimestampMs)
    }

    @Test
    fun `phrasing variants - timers`() {
        val (matcher, _) = matcherAt()

        val timer5m = matcher.match("Set a timer for 5 minutes")!!
        assertEquals(IntentType.SET_TIMER, timer5m.intent)
        assertEquals(300L, timer5m.durationSeconds)

        val timer5mShort = matcher.match("5 minute timer")!!
        assertEquals(IntentType.SET_TIMER, timer5mShort.intent)
        assertEquals(300L, timer5mShort.durationSeconds)

        val timerCompound = matcher.match("Timer 1 hour 30 minutes")!!
        assertEquals(IntentType.SET_TIMER, timerCompound.intent)
        assertEquals(5400L, timerCompound.durationSeconds)

        val timerHalf = matcher.match("Start a timer for an hour and a half")!!
        assertEquals(IntentType.SET_TIMER, timerHalf.intent)
        assertEquals(5400L, timerHalf.durationSeconds)
    }

    @Test
    fun `strict intent isolation and unknown utterances`() {
        val (matcher, _) = matcherAt()

        val remindAlarm = matcher.match("Remind me to set an alarm for 7 am")!!
        assertEquals(IntentType.CREATE_REMINDER, remindAlarm.intent)
        assertEquals("Set an alarm", remindAlarm.title)

        val remindTimer = matcher.match("Remind me to start a timer in 10 mins")!!
        assertEquals(IntentType.CREATE_REMINDER, remindTimer.intent)
        assertEquals("Start a timer", remindTimer.title)

        val timerWithAlarmWord = matcher.match("Set a timer for 5 minutes for alarm test")!!
        assertEquals(IntentType.SET_TIMER, timerWithAlarmWord.intent)
        assertEquals(300L, timerWithAlarmWord.durationSeconds)

        assertNull(matcher.match("What's the weather"))
        assertNull(matcher.match("Hello there"))
    }
}
