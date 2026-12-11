package ai.typhoon.app.data.db

import androidx.room.TypeConverter
import java.time.Instant

/**
 * Millisecond integers are the storage format; ISO-8601 strings are exposed to
 * tool payloads and logs where human readability matters.
 */
class Converters {
    @TypeConverter
    fun toIso(millis: Long?): String? = millis?.let { Instant.ofEpochMilli(it).toString() }

    @TypeConverter
    fun fromIso(iso: String?): Long? = iso?.let { Instant.parse(it).toEpochMilli() }
}
