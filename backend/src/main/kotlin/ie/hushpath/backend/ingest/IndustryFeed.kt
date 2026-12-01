package ie.hushpath.backend.ingest

import ie.hushpath.backend.Settings
import ie.hushpath.backend.db.IndustrialSitesTable
import ie.hushpath.backend.geo.Area
import java.net.URLEncoder
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory

/**
 * Industrial sites licensed by the EPA under the Industrial Emissions Directive, from the EPA's licence register
 * (LEAP). The register gives each site's address but not its position, so the address is looked up with
 * OpenStreetMap's geocoder, Nominatim, at most once a second as its usage policy asks.
 */
class IndustryFeed(
    private val area: Area,
    private val leapUrl: String = Settings.get(LEAP_URL_SETTING) ?: DEFAULT_LEAP_URL,
    private val nominatimUrl: String = Settings.get(NOMINATIM_URL_SETTING) ?: DEFAULT_NOMINATIM_URL
) : Feed {
    override val name = FeedNames.INDUSTRY
    override val every = 30.days
    override val ttl = 180.days

    override suspend fun refresh(http: Http): Int {
        val profiles = http.json("$leapUrl/LicenceProfile/list").jsonObject.getValue("list").jsonArray.map { it.jsonObject }
        val licensed = profiles.filter { it.text("activelicencetype") == LICENCE_TYPE && it.text("county") == COUNTY }

        val sites = licensed.mapNotNull { profile ->
            val regNo = profile.text("activelicenceregno") ?: return@mapNotNull null
            val licenceId = http.json("$leapUrl/LicenceProfile/byregno?licence_reg_no=${encode(regNo)}").jsonObject.text("active_licence_id")
                ?: return@mapNotNull null
            val licence = http.json("$leapUrl/Licence/fulllbyid?licence_id=${encode(licenceId)}").jsonObject
            val point = geocode(http, addressOf(licence)) ?: return@mapNotNull null
            Triple(regNo, profile.text("name") ?: regNo, point).takeIf { area.contains(point.first, point.second) }
        }
        check(sites.isNotEmpty()) { "None of the ${licensed.size} licensed sites could be placed in the area" }
        LoggerFactory.getLogger(IndustryFeed::class.java).info("Placed ${sites.size} of ${licensed.size} licensed sites in the area")
        return replaceRows(IndustrialSitesTable, sites) { (regNo, siteName, point) ->
            this[IndustrialSitesTable.licence] = regNo.take(32)
            this[IndustrialSitesTable.name] = siteName.take(255)
            this[IndustrialSitesTable.lat] = point.first
            this[IndustrialSitesTable.lng] = point.second
        }
    }

    private suspend fun geocode(http: Http, address: String): Pair<Double, Double>? {
        delay(NOMINATIM_PAUSE)
        val url = "$nominatimUrl/search?format=jsonv2&limit=1&countrycodes=ie&q=${encode(address)}"
        val match = http.json(url).jsonArray.firstOrNull()?.jsonObject ?: return null
        return match.text("lat")?.toDoubleOrNull()?.let { lat -> match.text("lon")?.toDoubleOrNull()?.let { lat to it } }
    }

    private fun encode(text: String) = URLEncoder.encode(text, Charsets.UTF_8)

    companion object {
        const val LEAP_URL_SETTING = "EPA_LEAP_URL"
        const val DEFAULT_LEAP_URL = "https://data.epa.ie/leap/api/v1"
        const val NOMINATIM_URL_SETTING = "NOMINATIM_URL"
        const val DEFAULT_NOMINATIM_URL = "https://nominatim.openstreetmap.org"
        private const val LICENCE_TYPE = "Industrial Emissions Licence"
        private const val COUNTY = "Dublin"
        private val NOMINATIM_PAUSE = 1_100.milliseconds

        private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

        /** The street address, without the Eircode, which the geocoder doesn't know. */
        internal fun addressOf(licence: JsonObject): String =
            listOfNotNull(licence.text("siteaddress1"), licence.text("siteaddress2"), licence.text("siteaddress3"), licence.text("sitecity"), "Ireland")
                .joinToString(", ")
    }
}
