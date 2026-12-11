package ai.typhoon.app.boot

import ai.typhoon.app.features.reminders.ReminderScheduler
import ai.typhoon.app.voice.wake.WakeWordService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * After a reboot or app update: re-arm reminders (alarms do not survive) and,
 * only if the user previously opted in to the wake word, restart the listener.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var reminderScheduler: ReminderScheduler
    @Inject lateinit var settings: ai.typhoon.app.data.SettingsStore

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                reminderScheduler.rescheduleAll()
                val snapshot = settings.current()
                if (snapshot.wakeWordEnabled) {
                    WakeWordService.start(context)
                }
            } catch (e: Exception) {
                android.util.Log.w("BootReceiver", "Restore failed: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }
}
