package ai.typhoon.app.features.reminders

import ai.typhoon.app.MainActivity
import ai.typhoon.app.R
import ai.typhoon.app.core.model.Reminder
import ai.typhoon.app.core.model.RepeatRule
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Delivers a fired reminder and re-arms repeating ones. */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var repository: RemindersRepository

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Reminder"
        val notes = intent.getStringExtra(EXTRA_NOTES).orEmpty()

        showNotification(context, id, title, notes)

        if (id <= 0) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminder = repository.byId(id)
                if (reminder != null && reminder.repeatRule != RepeatRule.NONE) {
                    val next = scheduler.nextOccurrence(reminder)
                    if (next != null) {
                        repository.reschedule(id, next)
                        scheduler.schedule(reminder.copy(triggerAt = next))
                    }
                } else {
                    repository.complete(id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun showNotification(context: Context, id: Long, title: String, notes: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_reminder_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.notif_reminder_channel_desc)
                },
            )
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            id.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_typhoon_orb)
            .setContentTitle(title)
            .setContentText(notes.ifBlank { context.getString(R.string.assistant_name) })
            .setStyle(NotificationCompat.BigTextStyle().bigText(notes))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        runCatching { manager.notify(id.toInt(), notification) }
    }

    companion object {
        const val ACTION_FIRE = "ai.typhoon.app.REMINDER_FIRE"
        const val EXTRA_ID = "reminder_id"
        const val EXTRA_TITLE = "reminder_title"
        const val EXTRA_NOTES = "reminder_notes"
        private const val CHANNEL_ID = "typhoon_reminders"
    }
}
