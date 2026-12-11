package ai.typhoon.app

import ai.typhoon.app.core.util.TimeParsing
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Time parsing drives alarms and reminders, so a wrong result is a real-world
 * failure. Tests pin "now" so results never depend on when CI runs.
 */
class TimeParsingTest {

    private val zone: ZoneId = ZoneId.of("Africa/Nairobi")
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 11, 14, 0) // Friday 2pm

    @Test
    fun `parses relative durations`() {
        assertEquals(600L, TimeParsing.parseDurationSeconds("in 10 minutes"))
        assertEquals(9000L, TimeParsing.parseDurationSeconds("in 2 hours 30 minutes"))
        assertEquals(5400L, TimeParsing.parseDurationSeconds("1.5 hours"))
        assertEquals(45L, TimeParsing.parseDurationSeconds("45 seconds"))
        assertEquals(600L, TimeParsing.parseDurationSeconds("10")) // bare number = minutes
    }

    @Test
    fun `parses spoken number words`() {
        assertEquals(300L, TimeParsing.parseDurationSeconds("five minutes"))
        assertEquals(1800L, TimeParsing.parseDurationSeconds("half an hour"))
        assertEquals(30L, TimeParsing.parseDurationSeconds("half a minute"))
        assertEquals(900L, TimeParsing.parseDurationSeconds("quarter of an hour"))
        assertEquals(1800L, TimeParsing.parseDurationSeconds("in half an hour"))
    }

    @Test
    fun `binds bare articles to the unit`() {
        // "an hour" is one hour, not "an" plus an unmatched unit.
        assertEquals(60L, TimeParsing.parseDurationSeconds("in a minute"))
        assertEquals(3600L, TimeParsing.parseDurationSeconds("in an hour"))
        assertEquals(3600L, TimeParsing.parseDurationSeconds("for an hour"))
    }

    @Test
    fun `ignores numbers that are not durations`() {
        // A date in the sentence must not be mistaken for a duration.
        assertEquals(null, TimeParsing.parseDurationSeconds("remind me on 25 december"))
    }

    @Test
    fun `parses clock times including meridiem`() {
        assertEquals(7, TimeParsing.parseClockTime("at 7")!!.hour)
        assertEquals(19, TimeParsing.parseClockTime("at 7 pm")!!.hour)
        assertEquals(0, TimeParsing.parseClockTime("at 12 am")!!.hour)
        assertEquals(12, TimeParsing.parseClockTime("at 12 pm")!!.hour)
        assertEquals(java.time.LocalTime.of(6, 45), TimeParsing.parseClockTime("at 06:45"))
    }

    @Test
    fun `parses tomorrow and next weekday`() {
        val tomorrow = TimeParsing.parseAbsolute("tomorrow at 9 am", now, zone)
        assertNotNull(tomorrow)
        val expected = LocalDateTime.of(2026, 12, 12, 9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, tomorrow)

        val monday = TimeParsing.parseAbsolute("monday at 9 am", now, zone)
        val expectedMonday = LocalDateTime.of(2026, 12, 14, 9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedMonday, monday)
    }

    @Test
    fun `rolls bare past time to tomorrow`() {
        val result = TimeParsing.parseAbsolute("at 9 am", now, zone)
        val expected = LocalDateTime.of(2026, 12, 12, 9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, result)
    }

    @Test
    fun `returns null for unparseable input`() {
        assertNull(TimeParsing.parseClockTime("sometime later"))
        assertNull(TimeParsing.parseDurationSeconds("ages"))
    }

    @Test
    fun `human readable duration is compact`() {
        assertEquals("10m 0s", TimeParsing.humanReadableDuration(600))
        assertEquals("1h 30m", TimeParsing.humanReadableDuration(5400))
    }
}
