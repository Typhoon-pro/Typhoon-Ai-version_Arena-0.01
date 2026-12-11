package ai.typhoon.app.tools.android

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory ring buffer of notifications captured by the listener service.
 *
 * Nothing is persisted: notification content leaves memory when the process
 * dies, and the buffer is capped at [MAX_ENTRIES]. A companion object is used
 * because the listener service is instantiated by the framework, not by Hilt.
 */
@Singleton
class NotificationStore @Inject constructor() {

    data class Captured(
        val packageName: String,
        val appLabel: String,
        val title: String,
        val text: String,
        val postedAt: Long,
        val isOngoing: Boolean,
    )

    private val entries = ConcurrentHashMap<String, Captured>()

    fun upsert(key: String, value: Captured) {
        entries[key] = value
        if (entries.size > MAX_ENTRIES) {
            entries.entries
                .sortedBy { it.value.postedAt }
                .take(entries.size - MAX_ENTRIES)
                .forEach { entries.remove(it.key) }
        }
    }

    fun remove(key: String) {
        entries.remove(key)
    }

    /** Newest first, excluding the current app and non-informative ongoing items. */
    fun recent(limit: Int = 20, excludePackage: String? = null): List<Captured> =
        entries.values
            .filter { !it.isOngoing }
            .filter { excludePackage == null || it.packageName != excludePackage }
            .sortedByDescending { it.postedAt }
            .take(limit)

    fun clear() = entries.clear()

    private companion object {
        const val MAX_ENTRIES = 120
    }
}
