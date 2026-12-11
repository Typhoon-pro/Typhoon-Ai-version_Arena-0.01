package ai.typhoon.app

import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.tools.android.NotificationListenerServiceImpl
import ai.typhoon.app.tools.android.NotificationStore
import ai.typhoon.app.voice.SpeechOutput
import ai.typhoon.app.work.UpdateCheckWorker
import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point.
 *
 * Beyond Hilt wiring this class does three deliberate things:
 *  1. hands the notification store to the framework-instantiated listener,
 *  2. warms the TTS engine so the first spoken reply is not delayed,
 *  3. schedules the weekly update check (opt-in respected inside the worker).
 *
 * It starts no background services and collects nothing.
 */
@HiltAndroidApp
class TyphoonApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notificationStore: NotificationStore
    @Inject lateinit var speechOutput: SpeechOutput
    @Inject lateinit var settings: SettingsStore

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        NotificationListenerServiceImpl.Holder.store = notificationStore

        appScope.launch {
            val snapshot = settings.current()
            speechOutput.initialize(snapshot.speechRate)
        }

        scheduleUpdateCheck()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

    private fun scheduleUpdateCheck() {
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS)
            .build()
        runCatching {
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                UpdateCheckWorker.UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
