package ai.typhoon.app.security

import ai.typhoon.app.data.db.AuditDao
import ai.typhoon.app.data.db.AuditEventEntity
import ai.typhoon.app.core.util.TimeProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Append-only record of sensitive actions (calls, SMS, permission changes,
 * cloud requests). The user can read and erase it from the Privacy dashboard.
 *
 * Deliberately stores no message bodies — only the action verb and a short,
 * redacted summary — so the log itself cannot leak personal content.
 */
@Singleton
class AuditLogger @Inject constructor(
    private val dao: AuditDao,
    private val time: TimeProvider,
) {
    data class Entry(val id: Long, val action: String, val detail: String, val timestamp: Long)

    fun observe(): Flow<List<Entry>> = dao.observeRecent(300).map { rows ->
        rows.map { Entry(it.id, it.action, it.detail, it.timestamp) }
    }

    suspend fun log(action: String, detail: String) {
        dao.insert(
            AuditEventEntity(
                action = action,
                detail = redact(detail),
                timestamp = time.nowMillis(),
            ),
        )
    }

    suspend fun eraseAll() = dao.clear()

    /** Strip long digit runs (phone numbers, codes) and email addresses. */
    private fun redact(detail: String): String =
        detail
            .replace(Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+"), "‹email›")
            .replace(Regex("\\b\\d{4,}\\b"), "‹number›")
            .take(200)
}
