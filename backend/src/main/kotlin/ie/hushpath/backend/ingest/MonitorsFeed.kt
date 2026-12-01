package ie.hushpath.backend.ingest

import ie.hushpath.backend.Settings
import ie.hushpath.backend.db.MonitorsTable
import ie.hushpath.backend.geo.Area
import kotlin.time.Duration.Companion.days
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Dublin City Council's Sonitus network: where its sound level and air quality monitors are. The API takes the
 * username and password Smart Dublin publishes for it, set as SONITUS_USERNAME and SONITUS_PASSWORD.
 */
class MonitorsFeed(
    private val area: Area,
    private val apiUrl: String = Settings.get(SONITUS_URL_SETTING) ?: DEFAULT_SONITUS_URL
) : Feed {
    override val name = FeedNames.MONITORS
    override val every = 1.days
    override val ttl = 30.days

    override suspend fun refresh(http: Http): Int {
        val username = Settings.get(USERNAME_SETTING)
        val password = Settings.get(PASSWORD_SETTING)
        check(username != null && password != null) { "$USERNAME_SETTING and $PASSWORD_SETTING are not set" }

        val answer = Json.parseToJsonElement(http.postForm("$apiUrl/monitors", mapOf("username" to username, "password" to password)))
        check(answer is JsonArray) { "Sonitus: ${(answer as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull ?: "unexpected answer"}" }
        val monitors = usableMonitors(answer).filter { area.contains(it.lat, it.lng) }
        check(monitors.isNotEmpty()) { "Sonitus listed no usable monitors in the area" }
        return replaceRows(MonitorsTable, monitors) { monitor ->
            this[MonitorsTable.serial] = monitor.serial
            this[MonitorsTable.kind] = monitor.kind
            this[MonitorsTable.label] = monitor.label.take(128)
            this[MonitorsTable.location] = monitor.location.take(255)
            this[MonitorsTable.lat] = monitor.lat
            this[MonitorsTable.lng] = monitor.lng
        }
    }

    data class Monitor(val serial: String, val kind: String, val label: String, val location: String, val lat: Double, val lng: Double)

    companion object {
        const val SONITUS_URL_SETTING = "SONITUS_URL"
        const val DEFAULT_SONITUS_URL = "https://data.smartdublin.ie/sonitus-api/api"
        const val USERNAME_SETTING = "SONITUS_USERNAME"
        const val PASSWORD_SETTING = "SONITUS_PASSWORD"

        /**
         * The monitors in service: not spares, not ones the list says are former or moved, and not an original whose
         * location has a "temp replacement" standing in for it.
         */
        internal fun usableMonitors(list: JsonArray): List<Monitor> {
            val all = list.mapNotNull { element ->
                val m = element.jsonObject
                fun text(name: String) = m[name]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val lat = text("latitude").toDoubleOrNull() ?: return@mapNotNull null
                val lng = text("longitude").toDoubleOrNull() ?: return@mapNotNull null
                val label = text("label")
                Monitor(text("serial_number"), if ("noise" in label.lowercase()) "noise" else "air", label, text("location"), lat, lng)
            }.filter { it.serial.isNotEmpty() }
            val replaced = all.map { it.location.lowercase() }.filter { "temp replacement" in it }
                .map { it.substringBefore("temp replacement").trim() }.toSet()
            return all.filterNot { m ->
                val label = m.label.lowercase()
                val location = m.location.lowercase()
                "spare" in label || "former" in label || location.startsWith("formerly") || location == "in office" || location in replaced
            }
        }
    }
}
