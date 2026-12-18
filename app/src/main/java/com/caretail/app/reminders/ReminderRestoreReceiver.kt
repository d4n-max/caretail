package com.caretail.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.caretail.app.data.local.database.DatabaseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * AlarmManager alarms are cleared when the device reboots and can drift after a
 * clock or time zone change. This receiver re-registers alarms for every active
 * reminder so care reminders keep firing without the user opening the app.
 */
class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HandledActions) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                restoreReminderAlarms(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val HandledActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )

        suspend fun restoreReminderAlarms(context: Context) {
            val notificationPreferences = NotificationPreferences(context)
            if (!notificationPreferences.areCareRemindersEnabled()) return
            val database = DatabaseProvider.getDatabase(context)
            val scheduler = ReminderNotificationScheduler(context, notificationPreferences)
            val petNames = mutableMapOf<Long, String>()
            val now = System.currentTimeMillis()
            database.reminderDao().getAllReminders().forEach { reminder ->
                val triggerAtMillis = ReminderRestorePlanner.restoreTriggerAtMillis(
                    dueAtMillis = reminder.dueAtMillis,
                    repeatType = reminder.repeatType,
                    isCompleted = reminder.isCompleted,
                    nowMillis = now,
                ) ?: return@forEach
                val petName = petNames.getOrPut(reminder.petId) {
                    database.petDao().getPetById(reminder.petId)?.name.orEmpty()
                }
                scheduler.rescheduleReminder(reminder.copy(dueAtMillis = triggerAtMillis), petName)
            }
        }
    }
}
