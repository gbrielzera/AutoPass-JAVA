package simulator

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.future.await
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration

data class ApiResponse(val status: Int, val body: JsonNode?, val headers: Map<String, List<String>>) {
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

/** Minimal JSON-over-HTTP client for the REST API (JDK HttpClient, awaited from coroutines). */
class ApiClient(private val baseUrl: String) {

    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    val mapper = ObjectMapper()

    suspend fun postJson(
        path: String,
        body: Map<String, Any?>,
        token: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): ApiResponse {
        val builder = request(path).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
        return send(builder, token, headers)
    }

    suspend fun postForm(path: String, fields: Map<String, String>): ApiResponse {
        val form = fields.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, StandardCharsets.UTF_8)}=${URLEncoder.encode(it.value, StandardCharsets.UTF_8)}"
        }
        val builder = request(path).header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
        return send(builder, null, emptyMap())
    }

    suspend fun get(path: String, token: String): ApiResponse = send(request(path).GET(), token, emptyMap())

    private fun request(path: String): HttpRequest.Builder =
        HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(30))

    private suspend fun send(builder: HttpRequest.Builder, token: String?, headers: Map<String, String>): ApiResponse {
        token?.let { builder.header("Authorization", "Bearer $it") }
        headers.forEach { (k, v) -> builder.header(k, v) }
        val response = http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString()).await()
        val text = response.body()
        val json = if (text.isNullOrBlank()) null else runCatching { mapper.readTree(text) }.getOrNull()
        return ApiResponse(response.statusCode(), json, response.headers().map())
    }
}

/** Fails with a readable message when a provisioning call did not return the expected status. */
fun ApiResponse.expect(status: Int, what: String): JsonNode {
    check(this.status == status) { "$what failed: HTTP ${this.status} ${body ?: ""}" }
    return body ?: error("$what returned an empty body")
}
