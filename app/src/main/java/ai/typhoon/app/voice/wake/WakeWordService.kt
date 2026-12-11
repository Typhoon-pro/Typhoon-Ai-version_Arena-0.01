package ai.typhoon.app.voice.wake

import ai.typhoon.app.MainActivity
import ai.typhoon.app.R
import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.security.ConsentManager
import ai.typhoon.app.voice.SpeechRecognizerManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * Optional background wake-word listener ("Hey Typhoon").
 *
 * Design constraints, chosen for honesty and battery:
 *  - Off by default; requires the ALWAYS_LISTEN consent *and* a microphone grant.
 *  - Runs as a `microphone` foreground service with a persistent notification,
 *    so the user always knows the mic is open.
 *  - Uses the platform recogniser on each short listening window rather than a
 *    hotword model: no bundled acoustic model, no always-on DSP, and it stops
 *    entirely when the screen is off for long periods.
 *  - Matching is fuzzy (Levenshtein on the recogniser's transcript) because the
 *    platform recogniser is not a dedicated hotword detector.
 */
@AndroidEntryPoint
class WakeWordService : Service() {

    @Inject lateinit var recognizer: SpeechRecognizerManager
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var consent: ConsentManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopJob: Job? = null
    private var listening = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundWithNotification()
        beginListeningLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun beginListeningLoop() {
        recognizer.eventFlow
            .onEach { event ->
                when (event) {
                    is SpeechRecognizerManager.Event.Final -> {
                        listening = false
                        if (matchesWakeWord(event.text)) {
                            onWakeWordDetected()
                        }
                        scheduleNextListen()
                    }
                    is SpeechRecognizerManager.Event.Error -> {
                        listening = false
                        scheduleNextListen(delayMs = 4_000)
                    }
                    is SpeechRecognizerManager.Event.EndOfSpeech -> {
                        // If speech ended without a final result, re-arm quickly.
                        scope.launch {
                            delay(800)
                            if (!listening) scheduleNextListen()
                        }
                    }
                    else -> Unit
                }
            }
            .launchIn(scope)

        scope.launch {
            val allowed = consent.isGranted(ConsentManager.Capability.ALWAYS_LISTEN) &&
                ai.typhoon.app.security.Permissions.isGranted(this@WakeWordService, android.Manifest.permission.RECORD_AUDIO)
            if (allowed) {
                scheduleNextListen(delayMs = 500)
            } else {
                stopSelf()
            }
        }
    }

    private fun scheduleNextListen(delayMs: Long = 1_200) {
        scope.launch {
            delay(delayMs)
            if (listening) return@launch
            if (!recognizer.isAvailable()) return@launch
            listening = true
            recognizer.start(preferOffline = true)
        }
    }

    /** Fuzzy match for "hey typhoon" against recogniser output. */
    internal fun matchesWakeWord(transcript: String): Boolean = WakeWordMatcher.matches(transcript)

    private fun onWakeWordDetected() {
        // One-shot: the service stays armed, but the UI opens in voice mode.
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_VOICE_MODE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_typhoon_orb)
            .setContentTitle(getString(R.string.notif_wake_title))
            .setContentText(getString(R.string.notif_wake_body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(
                0,
                getString(R.string.voice_tap_to_stop),
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID + 1, notification)
        startActivity(intent)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_wake_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_wake_channel_desc)
            setShowBadge(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundWithNotification() {
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_typhoon_orb)
            .setContentTitle(getString(R.string.notif_wake_title))
            .setContentText(getString(R.string.notif_wake_body))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.voice_tap_to_stop), stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        listening = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "typhoon_wake_word"
        private const val NOTIFICATION_ID = 42
        const val ACTION_STOP = "ai.typhoon.app.STOP_WAKE_WORD"

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, WakeWordService::class.java).apply { action = ACTION_STOP },
            )
        }
    }
}
