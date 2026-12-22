package mir.oslav.adrevenue.data.search

import androidx.annotation.Keep
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.kotlinx.json.json
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import mir.oslav.adrevenue.BuildConfig
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.AppJson

internal const val MAX_QUERY_LENGTH = 500
private const val SEARCH_URL = "https://developerknowledge.googleapis.com/v1/documents:searchDocumentChunks"
private const val ADMOB_FILTER = "uri = \"https://developers.google.com/admob/*\""

@Serializable
private data class SearchChunksResponse(
    val results: List<Chunk> = emptyList(),
    val error: JsonElement? = null,
)

@Serializable
private data class Chunk(
    val content: String = "",
    val relevanceScore: Double? = null,
    val document: Document? = null,
)

@Serializable
private data class Document(
    val title: String = "",
    val uri: String = "",
    val description: String? = null,
)

@Keep
@Serializable
data class DocumentationSearchResult(
    val title: String,
    val snippet: String,
    val url: String,
    val isGuide: Boolean = false,
)

fun interface DocumentationSearch {
    suspend fun search(query: String): DocumentationResponse
}

data class DocumentationResponse(
    val results: List<DocumentationSearchResult> = emptyList(),
    val problem: SearchProblem? = null,
)

enum class SearchProblem {
    NotConfigured, Offline, Timeout, Busy, AccessDenied, Rejected, Unavailable, InvalidResponse,
}

@Singleton
class DeveloperKnowledgeClient internal constructor(
    private val client: HttpClient,
    private val apiKey: String,
) : DocumentationSearch {
    @Inject
    constructor() : this(
        client = HttpClient(engineFactory = OkHttp) {
            followRedirects = false
            install(plugin = ContentNegotiation) { json(json = AppJson.Json) }
            install(plugin = HttpTimeout) {
                connectTimeoutMillis = AdMobApiConstants.ConnectTimeoutMillis
                requestTimeoutMillis = AdMobApiConstants.ReadTimeoutMillis
                socketTimeoutMillis = AdMobApiConstants.ReadTimeoutMillis
            }
        },
        apiKey = BuildConfig.DEVELOPER_KNOWLEDGE_API_KEY,
    )

    override suspend fun search(query: String): DocumentationResponse {
        if (apiKey.isBlank()) return DocumentationResponse(problem = SearchProblem.NotConfigured)
        return try {
            val response = client.get(urlString = SEARCH_URL) {
                parameter(key = "query", value = query.trim().take(n = MAX_QUERY_LENGTH))
                parameter(key = "filter", value = ADMOB_FILTER)
                parameter(key = "pageSize", value = 30)
                header("x-goog-api-key", apiKey)
                header("X-Android-Package", BuildConfig.APPLICATION_ID)
                if (BuildConfig.DEVELOPER_KNOWLEDGE_ANDROID_CERT.isNotBlank()) {
                    header("X-Android-Cert", BuildConfig.DEVELOPER_KNOWLEDGE_ANDROID_CERT)
                }
            }
            // A Google error envelope can otherwise decode as a successful empty results list.
            if (!response.status.isSuccess()) {
                val problem = when (response.status.value) {
                    400 -> SearchProblem.Rejected
                    401, 403 -> SearchProblem.AccessDenied
                    408, 504 -> SearchProblem.Timeout
                    429 -> SearchProblem.Busy
                    else -> SearchProblem.Unavailable
                }
                DocumentationResponse(problem = problem)
            } else {
                response.body<SearchChunksResponse>().toDocumentationResponse()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            val problem = when (failure) {
                is HttpRequestTimeoutException, is ConnectTimeoutException,
                is SocketTimeoutException -> SearchProblem.Timeout
                is UnknownHostException, is SocketException -> SearchProblem.Offline
                is SerializationException, is ContentConvertException,
                is NoTransformationFoundException -> SearchProblem.InvalidResponse
                else -> SearchProblem.Unavailable
            }
            DocumentationResponse(problem = problem)
        }
    }
}

private fun SearchChunksResponse.toDocumentationResponse(): DocumentationResponse {
    if (error != null) return DocumentationResponse(problem = SearchProblem.InvalidResponse)
    val pages = results.sortedByDescending { it.relevanceScore ?: 0.0 }
        .asSequence()
        .mapNotNull { chunk ->
            val document = chunk.document ?: return@mapNotNull null
            if (!document.uri.isAdMobUrl()) return@mapNotNull null
            val snippet = chunk.content.ifBlank { document.description.orEmpty() }.trim()
            if (snippet.isEmpty()) return@mapNotNull null
            DocumentationSearchResult(
                title = document.title.trim().ifBlank { document.uri },
                snippet = snippet,
                url = document.uri,
            )
        }
        .distinctBy { it.url }
        .take(n = 12)
        .toList()
    return DocumentationResponse(results = pages)
}

internal fun String.isAdMobUrl(): Boolean {
    val uri = try {
        URI(this)
    } catch (_: URISyntaxException) {
        return false
    }
    if (uri.scheme != "https" || uri.rawAuthority != "developers.google.com") return false
    val path = uri.path ?: return false
    return (path == "/admob" || path.startsWith(prefix = "/admob/")) &&
        '\\' !in path && path.split('/').none { it == "." || it == ".." }
}
