package ie.hushpath.backend.ingest

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.Closeable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** The HTTP the data feeds use: it names the app to the servers it calls and fails loudly on anything but data. */
class Http(private val client: HttpClient = defaultClient()) : Closeable {

    suspend fun text(url: String, headers: Map<String, String> = emptyMap()): String =
        checked(client.get(url) { headers.forEach { (name, value) -> header(name, value) } }, url).bodyAsText()

    suspend fun json(url: String, headers: Map<String, String> = emptyMap()): JsonElement = Json.parseToJsonElement(text(url, headers))

    suspend fun postForm(url: String, form: Map<String, String>): String =
        checked(client.submitForm(url, parameters { form.forEach { (name, value) -> append(name, value) } }), url).bodyAsText()

    /** Streams a large file to [into] without holding it in memory. */
    suspend fun download(url: String, into: File) {
        client.prepareGet(url).execute { response ->
            checked(response, url)
            withContext(Dispatchers.IO) {
                response.bodyAsChannel().toInputStream().use { Files.copy(it, into.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            }
        }
    }

    // A web page where data was expected usually means a site that blocks automated requests (or a login page).
    private fun checked(response: HttpResponse, url: String): HttpResponse {
        check(response.status.isSuccess()) { "$url answered ${response.status}" }
        check(response.contentType()?.match(ContentType.Text.Html) != true) {
            "$url sent a web page instead of data; the site may be blocking automated requests"
        }
        return response
    }

    override fun close() = client.close()

    companion object {
        private const val USER_AGENT = "HushPath/1.0 (quiet route scoring; data import)"

        fun defaultClient() = HttpClient(CIO) {
            install(HttpTimeout) {
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = 300_000
                requestTimeoutMillis = 30 * 60_000L
            }
            defaultRequest { header(HttpHeaders.UserAgent, USER_AGENT) }
        }
    }
}
