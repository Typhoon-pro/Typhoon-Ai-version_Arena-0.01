package ai.typhoon.app.features.reminders

import ai.typhoon.app.core.model.Reminder
import ai.typhoon.app.core.model.RepeatRule
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ai.typhoon.app.security.Permissions
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Schedules reminders with [AlarmManager.setExactAndAllowWhileIdle] — the only
 * API that fires on time in Doze without a foreground service.
 *
 * Exact alarms require SCHEDULE_EXACT_ALARM on Android 12+; when the user has
 * revoked it we degrade to [AlarmManager.setAndAllowWhileIdle] — the reminder
 * still fires, at worst a minute late, instead of being silently dropped.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: RemindersRepository,
) {
    private val alarmManager: AlarmManager by lazy {
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    }

    suspend fun save(reminder: Reminder): Long {
        val id = repository.insert(reminder)
        schedule(reminder.copy(id = id))
        return id
    }

    fun schedule(reminder: Reminder) {
        if (reminder.triggerAt <= System.currentTimeMillis()) return
        val pending = pendingIntent(reminder.id, reminder.title, reminder.notes)

        if (canScheduleExact()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                reminder.triggerAt,
                pending,
            )
        } else {
            // Inexact but always-allowed; still fires, just possibly a minute late.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pending)
        }
    }

    fun cancel(id: Long) {
        alarmManager.cancel(pendingIntent(id, "", ""))
    }

    /** Re-arm everything after a reboot or app update. */
    suspend fun rescheduleAll() {
        repository.observeUpcoming().first().forEach { schedule(it) }
    }

    /** Next occurrence for repeat rules, used after a reminder fires. */
    fun nextOccurrence(reminder: Reminder): Long? {
        val base = java.time.Instant.ofEpochMilli(reminder.triggerAt)
            .atZone(java.time.ZoneId.systemDefault())
        val next = when (reminder.repeatRule) {
            RepeatRule.NONE -> return null
            RepeatRule.DAILY -> base.plusDays(1)
            RepeatRule.WEEKLY -> base.plusWeeks(1)
            RepeatRule.WEEKDAYS -> {
                var candidate = base.plusDays(1)
                while (candidate.dayOfWeek.value == 6 || candidate.dayOfWeek.value == 7) {
                    candidate = candidate.plusDays(1)
                }
                candidate
            }
        }
        return next.toInstant().toEpochMilli()
    }

    private fun pendingIntent(id: Long, title: String, notes: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE
            putExtra(ReminderReceiver.EXTRA_ID, id)
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
            putExtra(ReminderReceiver.EXTRA_NOTES, notes)
        }
        return PendingIntent.getBroadcast(
            context,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun canScheduleExact(): Boolean = Permissions.canScheduleExactAlarms(context)
}
