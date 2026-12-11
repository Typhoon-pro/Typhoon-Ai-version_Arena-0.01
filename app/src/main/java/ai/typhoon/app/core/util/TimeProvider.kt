package ai.typhoon.app.core.util

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin, injectable clock. Keeping time behind an interface lets unit tests pin
 * "now" without touching the system clock.
 */
interface TimeProvider {
    fun nowMillis(): Long
    fun nowIso(): String
    /** Current timezone zone id, e.g. "Africa/Nairobi". */
    fun zoneId(): String
}

@Singleton
class SystemTimeProvider @Inject constructor() : TimeProvider {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun nowIso(): String =
        java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME
            .format(java.time.OffsetDateTime.now())

    override fun zoneId(): String = java.util.TimeZone.getDefault().id
}
