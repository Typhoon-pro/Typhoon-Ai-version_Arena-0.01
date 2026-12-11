package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.ToolCapability
import ai.typhoon.app.plugin.TyphoonTool
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Weather via Open-Meteo, which needs no API key and is free for
 * non-commercial use. Geocoding uses their companion endpoint, so the user can
 * say "weather in Kisumu" without us shipping a location database.
 */
class WeatherTool @Inject constructor() : TyphoonTool {
    override val name = "get_weather"
    override val description =
        "Get current weather and a short forecast for a city. Omit location to use the saved default."
    override val parameters = Schemas.obj(
        required = emptyList(),
        properties = mapOf(
            "location" to Schemas.string("City name, e.g. 'Kisumu'", required = false),
            "days" to Schemas.integer("Forecast days, 1-3"),
        ),
    )
    override val capabilities = setOf(ToolCapability.NETWORK)
    override val runsOffline = false

    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun execute(args: Args): ToolOutcome = withContext(Dispatchers.IO) {
        val location = args.string("location")
            ?: return@withContext ToolOutcome(false, "Which city should I check the weather for?")

        try {
            val place = geocode(location)
                ?: return@withContext ToolOutcome(
                    ok = false,
                    speech = "I couldn't find a place called $location.",
                )

            val days = (args.int("days") ?: 2).coerceIn(1, 3)
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${place.lat}&longitude=${place.lon}" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=$days"

            val body = get(url) ?: return@withContext ToolOutcome(false, "The weather service didn't answer.")
            val root = json.parseToJsonElement(body).jsonObject
            val current = root["current"]?.jsonObject
            val daily = root["daily"]?.jsonObject

            val temp = current?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull
            val feels = current?.get("apparent_temperature")?.jsonPrimitive?.doubleOrNull
            val humidity = current?.get("relative_humidity_2m")?.jsonPrimitive?.doubleOrNull
            val wind = current?.get("wind_speed_10m")?.jsonPrimitive?.doubleOrNull
            val code = current?.get("weather_code")?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            val condition = describe(code)

            if (temp == null) return@withContext ToolOutcome(false, "I couldn't read the weather data.")

            val todayMax = daily?.get("temperature_2m_max")?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull
            val todayMin = daily?.get("temperature_2m_min")?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull
            val rainChance = daily?.get("precipitation_probability_max")?.jsonArray?.firstOrNull()
                ?.jsonPrimitive?.content?.toIntOrNull()

            val speech = buildString {
                append("In ${place.name} it's ${temp.roundToInt()} degrees with $condition. ")
                append("Feels like ${feels?.roundToInt() ?: temp.roundToInt()} degrees. ")
                if (todayMax != null && todayMin != null) {
                    append("Today's range is ${todayMin.roundToInt()} to ${todayMax.roundToInt()}. ")
                }
                if (rainChance != null && rainChance >= 30) {
                    append("There's a $rainChance percent chance of rain. ")
                }
            }.trim()

            val display = buildString {
                appendLine("🌤️ **${place.name}** · ${temp.roundToInt()}°C · $condition")
                appendLine("Feels like ${feels?.roundToInt() ?: temp.roundToInt()}°C · Humidity ${humidity?.roundToInt() ?: "—"}% · Wind ${wind?.roundToInt() ?: "—"} km/h")
                if (todayMax != null && todayMin != null) {
                    appendLine("Today ${todayMin.roundToInt()}–${todayMax.roundToInt()}°C" + (rainChance?.let { " · $it% rain" } ?: ""))
                }
                append("_Source: Open-Meteo_")
            }

            ToolOutcome(
                ok = true,
                speech = speech,
                display = display,
                data = mapOf(
                    "tempC" to temp.toString(),
                    "condition" to condition,
                    "place" to place.name,
                ),
            )
        } catch (e: IOException) {
            ToolOutcome(false, "I couldn't reach the weather service. Check your connection.")
        } catch (e: Exception) {
            ToolOutcome(false, "Weather lookup failed: ${e.message}")
        }
    }

    private data class Place(val name: String, val lat: Double, val lon: Double)

    private fun geocode(name: String): Place? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
            URLEncoder.encode(name, "UTF-8") + "&count=1&language=en&format=json"
        val body = get(url) ?: return null
        val results = runCatching {
            json.parseToJsonElement(body).jsonObject["results"]?.jsonArray
        }.getOrNull() ?: return null
        val first = results.firstOrNull()?.jsonObject ?: return null
        return Place(
            name = first["name"]?.jsonPrimitive?.content ?: name,
            lat = first["latitude"]?.jsonPrimitive?.doubleOrNull ?: return null,
            lon = first["longitude"]?.jsonPrimitive?.doubleOrNull ?: return null,
        )
    }

    private fun get(url: String): String? = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", "TyphoonAssistant/1.0").build()
        http.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    private fun describe(code: Int): String = when (code) {
        0 -> "clear skies"
        1 -> "mostly clear skies"
        2 -> "partly cloudy skies"
        3 -> "overcast skies"
        45, 48 -> "fog"
        51, 53, 55, 56, 57 -> "light drizzle"
        61, 63, 65 -> "rain"
        66, 67 -> "freezing rain"
        71, 73, 75, 77 -> "snow"
        80, 81, 82 -> "rain showers"
        85, 86 -> "snow showers"
        95 -> "thunderstorms"
        96, 99 -> "thunderstorms with hail"
        else -> "mixed conditions"
    }

    private fun Double.roundToInt(): Int = Math.round(this).toInt()
}
