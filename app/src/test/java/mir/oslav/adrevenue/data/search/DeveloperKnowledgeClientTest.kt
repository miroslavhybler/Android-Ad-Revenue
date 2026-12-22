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
        assertNull(url.queryParameter("key"))
        assertNull(response.problem)
        assertEquals(listOf("Banner", "Ads"), response.results.map { it.title })
        assertEquals("# Heading\n\n- **Item**\n- Next", response.results.first().snippet)
        assertEquals("Ad sizes", response.results.last().snippet)
    }

    @Test
    fun missingKeyDoesNotAttemptNetworkOrReportNoMatches() {
        var contacted = false
        val response = search(key = " ", inspect = { contacted = true })
        assertFalse(contacted)
        assertEquals(SearchProblem.NotConfigured, response.problem)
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
        key: String = "fixture",
        status: Int = 200,
        jsonBody: String = "{}",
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
                        .body(jsonBody.toResponseBody())
                        .build()
                }
            }
        }.use { client ->
            DeveloperKnowledgeClient(client = client, apiKey = key).search(query = query)
        }
    }
}
