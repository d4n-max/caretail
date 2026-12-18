package com.caretail.app.reminders

import java.util.Calendar

/**
 * Decides when an active reminder should fire after its alarm was lost
 * (device reboot, clock or time zone change, app update).
 *
 * - Future reminders keep their stored due time.
 * - Overdue repeating reminders move to the next occurrence after [nowMillis].
 *   The stored Room due date is not advanced (see docs/NOTIFICATIONS.md), so this
 *   is computed from the original due date.
 * - Overdue one-time reminders are not re-notified: they already show as overdue
 *   in the app, and firing a burst of stale notifications after a reboot is noise.
 */
object ReminderRestorePlanner {
    fun restoreTriggerAtMillis(
        dueAtMillis: Long,
        repeatType: String,
        isCompleted: Boolean,
        nowMillis: Long,
    ): Long? {
        if (isCompleted) return null
        if (dueAtMillis > nowMillis) return dueAtMillis
        return nextOccurrenceAfter(dueAtMillis, repeatType, nowMillis)
    }

    fun nextOccurrenceAfter(dueAtMillis: Long, repeatType: String, nowMillis: Long): Long? {
        val calendar = Calendar.getInstance().apply { timeInMillis = dueAtMillis }
        do {
            when (repeatType) {
                "Daily" -> calendar.add(Calendar.DAY_OF_YEAR, 1)
                "Weekly" -> calendar.add(Calendar.DAY_OF_YEAR, 7)
                "Monthly" -> calendar.add(Calendar.MONTH, 1)
                "Yearly" -> calendar.add(Calendar.YEAR, 1)
                else -> return null
            }
        } while (calendar.timeInMillis <= nowMillis)
        return calendar.timeInMillis
    }
}
