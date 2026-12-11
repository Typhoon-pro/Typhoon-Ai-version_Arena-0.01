package ai.typhoon.app.work

import ai.typhoon.app.BuildConfig
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Weekly check against the GitHub Releases API for a newer version.
 *
 * Typhoon never auto-installs: it posts a notification that opens the release
 * page, so the user decides. The check is skipped entirely in debug builds and
 * fails silently offline (Result.success, since retrying a nicety is wasteful).
 */
@HiltWorker
class UpdateCheckWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun doWork(): Result {
        if (BuildConfig.DEBUG) return Result.success()

        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        return runCatching {
            val request = Request.Builder()
                .url(BuildConfig.UPDATE_MANIFEST_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "TyphoonAssistant/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return Result.success()
                val body = response.body?.string() ?: return Result.success()
                val root = json.parseToJsonElement(body).jsonObject
                val tag = root["tag_name"]?.jsonPrimitive?.content?.removePrefix("v") ?: return Result.success()
                val url = root["html_url"]?.jsonPrimitive?.content ?: return Result.success()

                if (isNewer(tag, BuildConfig.VERSION_NAME)) {
                    notifyUpdate(tag, url)
                }
                Result.success()
            }
        }.getOrElse { Result.success() }
    }

    /** Delegates to [Version] so the comparison is unit-testable. */
    internal fun isNewer(candidate: String, current: String): Boolean =
        ai.typhoon.app.core.util.Version.isNewer(candidate, current)

    private fun notifyUpdate(version: String, url: String) {
        val context = applicationContext
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Updates",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        val pending = PendingIntent.getActivity(
            context,
            0,
            Intent(Intent.ACTION_VIEW, Uri.parse(url)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(ai.typhoon.app.R.drawable.ic_typhoon_orb)
            .setContentTitle("Typhoon $version is available")
            .setContentText("Tap to see what's new. You're on ${BuildConfig.VERSION_NAME}.")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val UNIQUE_NAME = "typhoon_update_check"
        private const val CHANNEL_ID = "typhoon_updates"
        private const val NOTIFICATION_ID = 7
    }
}
