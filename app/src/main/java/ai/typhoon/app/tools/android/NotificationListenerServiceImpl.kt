package ai.typhoon.app.tools.android

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Captures notifications into [NotificationStore] so Typhoon can answer
 * "what did I miss?".
 *
 * The system binds this service directly, so Hilt cannot inject a constructor
 * dependency. The store is therefore reached through [Holder], which the
 * application class populates at startup.
 */
class NotificationListenerServiceImpl : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val store = Holder.store ?: return
        if (sbn.packageName == packageName) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val isOngoing = sbn.isOngoing ||
            (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

        val label = runCatching {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)

        store.upsert(
            key = sbn.key ?: "${sbn.packageName}:${sbn.id}",
            value = NotificationStore.Captured(
                packageName = sbn.packageName,
                appLabel = label,
                title = title.take(120),
                text = text.take(300),
                postedAt = sbn.postTime,
                isOngoing = isOngoing,
            ),
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        sbn.key?.let { Holder.store?.remove(it) }
    }

    /** Populated by [ai.typhoon.app.TyphoonApplication]. */
    object Holder {
        @Volatile
        var store: NotificationStore? = null
    }
}
