package com.caretail.app.reminders

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderRestorePlannerTest {
    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour
    private val now = millis(2026, Calendar.DECEMBER, 17, 12)

    @Test
    fun futureReminderKeepsItsDueTime() {
        val due = now + 3 * hour
        assertEquals(due, ReminderRestorePlanner.restoreTriggerAtMillis(due, "None", false, now))
        assertEquals(due, ReminderRestorePlanner.restoreTriggerAtMillis(due, "Weekly", false, now))
    }

    @Test
    fun completedReminderIsNotRestored() {
        assertNull(ReminderRestorePlanner.restoreTriggerAtMillis(now + hour, "Daily", true, now))
    }

    @Test
    fun overdueOneTimeReminderIsNotRenotified() {
        assertNull(ReminderRestorePlanner.restoreTriggerAtMillis(now - hour, "None", false, now))
    }

    @Test
    fun overdueDailyReminderMovesToNextOccurrence() {
        val due = now - 3 * day - hour
        assertEquals(now + day - hour, ReminderRestorePlanner.restoreTriggerAtMillis(due, "Daily", false, now))
    }

    @Test
    fun overdueMonthlyReminderKeepsDayOfMonth() {
        val due = millis(2026, Calendar.OCTOBER, 5, 9)
        assertEquals(
            millis(2027, Calendar.JANUARY, 5, 9),
            ReminderRestorePlanner.restoreTriggerAtMillis(due, "Monthly", false, now),
        )
    }

    @Test
    fun unknownRepeatTypeIsNotRestoredWhenOverdue() {
        assertNull(ReminderRestorePlanner.nextOccurrenceAfter(now - hour, "Hourly", now))
    }

    private fun millis(year: Int, month: Int, dayOfMonth: Int, hourOfDay: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, dayOfMonth, hourOfDay, 0, 0)
        }.timeInMillis
}
