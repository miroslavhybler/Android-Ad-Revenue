package mir.oslav.adrevenue.data.search

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.core.AppJson
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperKnowledgeClientTest {
    private val page = "https://developers.google.com/admob/android/banner"

    @Test
    fun sendsTrimmedQueryAndAdMobFilterAndPreservesBestMarkdownExcerpt() {
        var request: Request? = null
        val response = search(
            query = "  show rate & eCPM  ",
            inspect = { request = it },
            jsonBody = """
                {"results": [
                  {"document":{"title":"Banner","uri":"$page"},"content":"Less useful","relevanceScore":0.2},
                  {"document":{"uri":"https://developers.google.com/maps"},"content":"Other product"},
                  {"document":{"title":"Banner","uri":"$page"},"content":"# Heading\n\n- **Item**\n- Next","relevanceScore":0.9},
                  {"document":{"title":"Ads","uri":"$page/size","description":"Ad sizes"},"content":" ","relevanceScore":0.7}
                ],"nextPageToken":"next"}
            """.trimIndent(),
        )
        val url = checkNotNull(request).url
        assertEquals("show rate & eCPM", url.queryParameter("query"))
        assertEquals("uri = \"https://developers.google.com/admob/*\"", url.queryParameter("filter"))
        assertNull(response.problem)
        assertEquals(listOf("Banner", "Ads"), response.results.map { it.title })
        assertEquals("# Heading\n\n- **Item**\n- Next", response.results.first().snippet)
        assertEquals("Ad sizes", response.results.last().snippet)
    }

    @Test
    fun sendsOnlyPublicSearchParametersWithoutCredentialsOrAppIdentity() {
        var sent: Request? = null
        val response = search(inspect = { sent = it })
        val request = checkNotNull(sent)
        assertEquals("GET", request.method)
        assertTrue(request.url.isHttps)
        assertEquals("developerknowledge.googleapis.com", request.url.host)
        assertEquals("/v1/documents:searchDocumentChunks", request.url.encodedPath)
        assertEquals(setOf("query", "filter", "pageSize"), request.url.queryParameterNames)
        for (header in listOf("Authorization", "X-Goog-Api-Key", "X-Android-Package", "X-Android-Cert")) {
            assertNull(header, request.header(header))
        }
        assertEquals(DocumentationResponse(), response)
    }

    @Test
    fun readsRetryInfoAmongOtherGoogleErrorDetailsAndRoundsUpFractionalSeconds() {
        for ((delay, expected) in mapOf("60s" to 60L, "12.000s" to 12L, "0.001s" to 1L, "1.5s" to 2L)) {
            val response = search(
                status = 429,
                jsonBody = """
                    {"error":{"code":429,"details":[
                      {"@type":"type.googleapis.com/google.rpc.ErrorInfo","retryDelay":"999s"},
                      {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"$delay"}
                    ]}}
                """.trimIndent(),
            )
            assertEquals(DocumentationResponse(problem = SearchProblem.Busy, retryAfterSeconds = expected), response)
        }
    }

    @Test
    fun preservesRateLimitWhenRetryDetailsAreMissingOrMalformed() {
        for (body in listOf(
            "{",
            """{"error":{"details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","retryDelay":"3s"}]}}""",
            """{"error":{"details":[{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"-2s"}]}}""",
        )) {
            assertEquals(DocumentationResponse(problem = SearchProblem.Busy), search(status = 429, jsonBody = body))
        }
        val headers = listOf("Retry-After" to "42")
        assertEquals(42L, search(status = 429, responseHeaders = headers, jsonBody = "{").retryAfterSeconds)
        assertNull(search(status = 500, responseHeaders = headers).retryAfterSeconds)
    }

    @Test
    fun respectsFreshnessAndRevalidationDirectivesOnSuccessfulResponses() {
        assertNull(search().cacheMaxAgeSeconds)
        for (directive in listOf("no-store", "No-Cache", "must-revalidate", "max-age=0", "max-age=invalid")) {
            val response = search(responseHeaders = listOf("Cache-Control" to directive))
            assertEquals(directive, 0L, response.cacheMaxAgeSeconds)
        }
        val fresh = listOf("Cache-Control" to "private, Max-Age=\"60\", must-revalidate")
        assertEquals(55L, search(responseHeaders = fresh + ("Age" to "5")).cacheMaxAgeSeconds)
        assertEquals(0L, search(responseHeaders = fresh + ("Age" to "61")).cacheMaxAgeSeconds)
        assertEquals(0L, search(responseHeaders = fresh + ("Cache-Control" to "no-store")).cacheMaxAgeSeconds)
        assertNull(search(responseHeaders = fresh, status = 429).cacheMaxAgeSeconds)
    }

    @Test
    fun distinguishesEmptyResultsFromInvalidResponses() {
        assertEquals(DocumentationResponse(), search(jsonBody = "{}"))
        assertEquals(DocumentationResponse(), search(jsonBody = """{"results":[]}"""))
        assertEquals(SearchProblem.InvalidResponse, search(jsonBody = "{").problem)
        assertEquals(SearchProblem.InvalidResponse, search(jsonBody = """{"error":{}}""").problem)
    }

    @Test
    fun mapsHttpFailuresBeforeDecodingResults() {
        for ((status, expected) in mapOf(
            400 to SearchProblem.Rejected,
            401 to SearchProblem.AccessDenied,
            403 to SearchProblem.AccessDenied,
            408 to SearchProblem.Timeout,
            429 to SearchProblem.Busy,
            500 to SearchProblem.Unavailable,
            504 to SearchProblem.Timeout,
        )) {
            val response = search(status = status, jsonBody = """{"error":{"code":$status}}""")
            assertEquals("HTTP $status", DocumentationResponse(problem = expected), response)
        }
    }

    @Test
    fun distinguishesConnectionFailureFromTimeout() {
        assertEquals(SearchProblem.Offline, search(inspect = { throw UnknownHostException() }).problem)
        assertEquals(SearchProblem.Timeout, search(inspect = { throw SocketTimeoutException() }).problem)
    }

    @Test
    fun acceptsOnlyHttpsAdMobPagesIncludingGuideAnchors() {
        assertTrue("https://developers.google.com/admob".isAdMobUrl())
        assertTrue("$page?hl=en#example".isAdMobUrl())
        for (invalid in listOf(
            "http://developers.google.com/admob",
            "https://developers.google.com/admob-lookalike",
            "https://developers.google.com.example.org/admob",
            "https://example.org@developers.google.com/admob",
            "https://developers.google.com:8080/admob",
            "https://developers.google.com/admob/%2e%2e/maps",
            "invalid url",
        )) {
            assertFalse(invalid, invalid.isAdMobUrl())
        }
    }

    // OkHttp's application interceptor returns before the transport opens a socket.
    private fun search(
        query: String = "test ads",
        status: Int = 200,
        jsonBody: String = "{}",
        responseHeaders: List<Pair<String, String>> = emptyList(),
        inspect: (Request) -> Unit = {},
    ): DocumentationResponse = runBlocking {
        HttpClient(engineFactory = OkHttp) {
            install(plugin = ContentNegotiation) { json(json = AppJson.Json) }
            engine {
                addInterceptor { chain ->
                    val request = chain.request()
                    inspect(request)
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(status)
                        .message("Test response")
                        .header("Content-Type", "application/json")
                        .apply { responseHeaders.forEach { (name, value) -> addHeader(name, value) } }
                        .body(jsonBody.toResponseBody())
                        .build()
                }
            }
        }.use { client ->
            DeveloperKnowledgeClient(client = client).search(query = query)
        }
    }
}
