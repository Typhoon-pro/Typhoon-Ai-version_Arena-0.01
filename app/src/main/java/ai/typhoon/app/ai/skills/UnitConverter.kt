package ai.typhoon.app.ai.skills

import java.util.Locale

/**
 * Offline unit conversion with explicit, inspectable factor tables.
 * Every factor is expressed relative to a base unit per dimension.
 */
object UnitConverter {

    private data class Unit(val aliases: Set<String>, val factor: Double)

    private val LENGTH = listOf(
        Unit(setOf("mm", "millimetre", "millimetres", "millimeter", "millimeters"), 0.001),
        Unit(setOf("cm", "centimetre", "centimetres", "centimeter", "centimeters"), 0.01),
        Unit(setOf("m", "metre", "metres", "meter", "meters"), 1.0),
        Unit(setOf("km", "kilometre", "kilometres", "kilometer", "kilometers"), 1000.0),
        Unit(setOf("in", "inch", "inches"), 0.0254),
        Unit(setOf("ft", "foot", "feet"), 0.3048),
        Unit(setOf("yd", "yard", "yards"), 0.9144),
        Unit(setOf("mi", "mile", "miles"), 1609.344),
    )

    private val MASS = listOf(
        Unit(setOf("mg", "milligram", "milligrams"), 0.000001),
        Unit(setOf("g", "gram", "grams"), 0.001),
        Unit(setOf("kg", "kilogram", "kilograms", "kilo", "kilos"), 1.0),
        Unit(setOf("t", "tonne", "tonnes"), 1000.0),
        Unit(setOf("lb", "lbs", "pound", "pounds"), 0.45359237),
        Unit(setOf("oz", "ounce", "ounces"), 0.028349523125),
    )

    private val VOLUME = listOf(
        Unit(setOf("ml", "millilitre", "millilitres", "milliliter", "milliliters"), 0.001),
        Unit(setOf("l", "litre", "litres", "liter", "liters"), 1.0),
        Unit(setOf("cup", "cups"), 0.24),
        Unit(setOf("pint", "pints"), 0.473176),
        Unit(setOf("gal", "gallon", "gallons"), 3.78541),
    )

    private val TIME = listOf(
        Unit(setOf("s", "sec", "second", "seconds"), 1.0),
        Unit(setOf("min", "minute", "minutes"), 60.0),
        Unit(setOf("h", "hr", "hour", "hours"), 3600.0),
        Unit(setOf("day", "days"), 86_400.0),
        Unit(setOf("week", "weeks"), 604_800.0),
    )

    private val DATA = listOf(
        Unit(setOf("byte", "bytes", "b"), 1.0),
        Unit(setOf("kb", "kilobyte", "kilobytes"), 1024.0),
        Unit(setOf("mb", "megabyte", "megabytes"), 1024.0 * 1024),
        Unit(setOf("gb", "gigabyte", "gigabytes"), 1024.0 * 1024 * 1024),
        Unit(setOf("tb", "terabyte", "terabytes"), 1024.0 * 1024 * 1024 * 1024),
    )

    private val ALL = listOf(LENGTH, MASS, VOLUME, TIME, DATA)

    /** Result of a conversion, including display strings ready for speech. */
    data class Result(val formatted: String, val value: Double, val from: String, val to: String)

    /** Convert [amount] from [from] to [to]; null when unknown or mismatched. */
    fun convert(amount: Double, from: String, to: String): Result? {
        val f = from.lowercase(Locale.ROOT).trim()
        val t = to.lowercase(Locale.ROOT).trim()

        for (dimension in ALL) {
            val fromUnit = dimension.firstOrNull { f in it.aliases } ?: continue
            val toUnit = dimension.firstOrNull { t in it.aliases } ?: continue
            val base = amount * fromUnit.factor
            val converted = base / toUnit.factor
            val formatted = formatNumber(converted)
            return Result(formatted, converted, f, t)
        }
        return convertTemperature(amount, f, t)
    }

    private fun convertTemperature(amount: Double, from: String, to: String): Result? {
        val isC = from in setOf("c", "celsius", "°c", "centigrade")
        val isF = from in setOf("f", "fahrenheit", "°f")
        val isK = from in setOf("k", "kelvin")
        if (!(isC || isF || isK)) return null

        val celsius = when {
            isC -> amount
            isF -> (amount - 32.0) * 5.0 / 9.0
            else -> amount - 273.15
        }
        val value = when {
            to in setOf("c", "celsius", "°c", "centigrade") -> celsius
            to in setOf("f", "fahrenheit", "°f") -> celsius * 9.0 / 5.0 + 32.0
            to in setOf("k", "kelvin") -> celsius + 273.15
            else -> return null
        }
        return Result(formatNumber(value), value, from, to)
    }

    private fun formatNumber(value: Double): String {
        val rounded = Math.round(value * 10_000.0) / 10_000.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
        else "%.4f".format(rounded).trimEnd('0').trimEnd('.')
    }

    /** Every unit alias, for the skill router's keyword check. */
    fun knownUnits(): Set<String> = ALL.flatten().flatMap { it.aliases }.toSet() +
        setOf("c", "celsius", "f", "fahrenheit", "kelvin", "°c", "°f", "kmh", "mph", "mps", "kph")

    /** Speed conversions, handled separately because they compose two dimensions. */
    fun convertSpeed(amount: Double, from: String, to: String): Result? {
        val toMps = when (from.lowercase()) {
            "kmh", "kph", "km/h" -> 1000.0 / 3600.0
            "mph", "mi/h" -> 1609.344 / 3600.0
            "mps", "m/s" -> 1.0
            else -> return null
        }
        val fromMps = when (to.lowercase()) {
            "kmh", "kph", "km/h" -> 1000.0 / 3600.0
            "mph", "mi/h" -> 1609.344 / 3600.0
            "mps", "m/s" -> 1.0
            else -> return null
        }
        val value = amount * toMps / fromMps
        return Result(formatNumber(value), value, from, to)
    }
}
