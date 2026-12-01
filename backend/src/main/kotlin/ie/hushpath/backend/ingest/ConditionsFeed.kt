package ie.hushpath.backend.ingest

import ie.hushpath.backend.db.ConditionsTable
import ie.hushpath.backend.geo.Area
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Right now's rain, wind and air quality for the middle of the area, from Open-Meteo (free, no key). They come from
 * forecast models, so they say what the weather and air are like across the city, not on one street. The weather
 * and the air are asked for separately, and the feed only fails when neither answers.
 */
class ConditionsFeed(
    private val area: Area,
    private val weatherUrl: String = WEATHER_URL,
    private val airUrl: String = AIR_URL
) : Feed {
    override val name = FeedNames.CONDITIONS
    override val every = 30.minutes

    // Conditions change in hours, so after this long they stop counting rather than describe the wrong weather.
    override val ttl = 3.hours

    override suspend fun refresh(http: Http): Int {
        val lat = (area.south + area.north) / 2
        val lng = (area.west + area.east) / 2
        val at = "latitude=$lat&longitude=$lng"
        val weather = runCatching { http.json("$weatherUrl?$at&current=precipitation,wind_speed_10m") }
        val air = runCatching { http.json("$airUrl?$at&current=pm2_5,nitrogen_dioxide") }
        val conditions = parseConditions(weather.getOrNull(), air.getOrNull())
        check(conditions != null) {
            "Open-Meteo gave neither weather nor air quality: ${(weather.exceptionOrNull() ?: air.exceptionOrNull())?.message}"
        }
        return replaceRows(ConditionsTable, listOf(conditions)) { c ->
            this[ConditionsTable.id] = 1
            this[ConditionsTable.rainMmPerHour] = c.rainMmPerHour
            this[ConditionsTable.windKmh] = c.windKmh
            this[ConditionsTable.pm25] = c.pm25
            this[ConditionsTable.no2] = c.no2
        }
    }

    data class Conditions(val rainMmPerHour: Double?, val windKmh: Double?, val pm25: Double?, val no2: Double?)

    companion object {
        const val WEATHER_URL = "https://api.open-meteo.com/v1/forecast"
        const val AIR_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"

        /** Null when neither answer holds a single usable number. */
        internal fun parseConditions(weather: JsonElement?, air: JsonElement?): Conditions? {
            val w = weather.current()
            val a = air.current()
            val conditions = Conditions(w.number("precipitation"), w.number("wind_speed_10m"), a.number("pm2_5"), a.number("nitrogen_dioxide"))
            return conditions.takeIf { listOfNotNull(it.rainMmPerHour, it.windKmh, it.pm25, it.no2).isNotEmpty() }
        }

        private fun JsonElement?.current(): JsonObject? = (this as? JsonObject)?.get("current") as? JsonObject

        // A model can return null for a value it has no data for, and a negative reading is an error, not a measurement.
        private fun JsonObject?.number(key: String): Double? =
            runCatching { this?.get(key)?.jsonPrimitive?.doubleOrNull }.getOrNull()?.takeIf { it.isFinite() && it >= 0 }
    }
}
