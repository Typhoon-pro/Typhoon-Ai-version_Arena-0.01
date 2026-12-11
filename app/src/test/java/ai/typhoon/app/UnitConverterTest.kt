package ai.typhoon.app

import ai.typhoon.app.ai.skills.UnitConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UnitConverterTest {

    @Test
    fun `converts within a dimension`() {
        assertEquals("1.6093", UnitConverter.convert(1.0, "mile", "km")!!.formatted)
        assertEquals("1000", UnitConverter.convert(1.0, "km", "m")!!.formatted)
        assertEquals("2.2046", UnitConverter.convert(1.0, "kg", "lb")!!.formatted)
        // 1609.344 m is 1.609344 km, not 1 km — the rounding is to four decimals.
        assertEquals("1.6093", UnitConverter.convert(1609.344, "m", "km")?.formatted)
        assertEquals("1", UnitConverter.convert(1000.0, "m", "km")?.formatted)
    }

    @Test
    fun `converts temperature`() {
        assertEquals("212", UnitConverter.convert(100.0, "celsius", "fahrenheit")!!.formatted)
        assertEquals("0", UnitConverter.convert(32.0, "fahrenheit", "celsius")!!.formatted)
        assertEquals("300", UnitConverter.convert(26.85, "celsius", "kelvin")!!.formatted)
    }

    @Test
    fun `converts data sizes`() {
        assertEquals("1024", UnitConverter.convert(1.0, "mb", "kb")!!.formatted)
        assertEquals("1", UnitConverter.convert(1024.0, "mb", "gb")!!.formatted)
    }

    @Test
    fun `converts speed`() {
        assertEquals("36", UnitConverter.convertSpeed(10.0, "mps", "kmh")!!.formatted)
    }

    @Test
    fun `refuses cross-dimension conversions`() {
        assertNull(UnitConverter.convert(5.0, "kg", "km"))
        assertNull(UnitConverter.convert(5.0, "banana", "km"))
        assertNotNull(UnitConverter.convert(5.0, "cups", "ml"))
    }
}
