package ie.hushpath.backend.ingest

import ie.hushpath.backend.Settings
import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A file in a data.gov.ie dataset. */
data class CkanResource(val name: String, val format: String, val url: String, val created: String)

/** data.gov.ie's catalogue API, used to find the newest file in a dataset rather than fixing its address in code. */
class Ckan(private val http: Http, private val base: String = Settings.get(CKAN_URL_SETTING) ?: DEFAULT_CKAN_URL) {

    suspend fun resources(datasetId: String): List<CkanResource> =
        resourcesOf(call("package_show?id=${encode(datasetId)}").jsonObject)

    /** Every file of every dataset matching [query], with the title of the dataset each came from. */
    suspend fun search(query: String, rows: Int = 50): List<Pair<String, CkanResource>> =
        call("package_search?q=${encode(query)}&rows=$rows").jsonObject.getValue("results").jsonArray.flatMap { dataset ->
            val title = dataset.jsonObject["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            resourcesOf(dataset.jsonObject).map { title to it }
        }

    private suspend fun call(path: String) = http.json("$base/$path").jsonObject.also {
        check(it["success"]?.jsonPrimitive?.content == "true") { "data.gov.ie said no to $path" }
    }.getValue("result")

    private fun resourcesOf(dataset: JsonObject) = dataset["resources"]?.jsonArray.orEmpty().map { it.jsonObject }.mapNotNull { r ->
        val url = r["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
        CkanResource(
            name = r["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            format = r["format"]?.jsonPrimitive?.contentOrNull.orEmpty().trim('.').lowercase(),
            url = url,
            created = r["created"]?.jsonPrimitive?.contentOrNull.orEmpty()
        )
    }

    private fun encode(text: String) = URLEncoder.encode(text, Charsets.UTF_8)

    companion object {
        const val CKAN_URL_SETTING = "CKAN_URL"
        const val DEFAULT_CKAN_URL = "https://data.gov.ie/api/3/action"
    }
}
