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
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.AppJson

internal const val MAX_QUERY_LENGTH = 500
private const val SEARCH_URL = "https://developerknowledge.googleapis.com/v1/documents:searchDocumentChunks"
private const val ADMOB_FILTER = "uri = \"https://developers.google.com/admob/*\""
private const val RETRY_INFO_TYPE = "type.googleapis.com/google.rpc.RetryInfo"
private val retryDelayPattern = Regex("""([0-9]{1,12})(?:\.([0-9]{1,9}))?s""")

@Serializable
private data class SearchChunksResponse(
    val results: List<Chunk> = emptyList(),
    val error: SearchError? = null,
)

@Serializable
private data class SearchError(val details: List<ErrorDetail> = emptyList())

@Serializable
private data class ErrorDetail(
    @SerialName("@type") val type: String = "",
    val retryDelay: String? = null,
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
    val retryAfterSeconds: Long? = null,
    val cacheMaxAgeSeconds: Long? = null,
    val fromCache: Boolean = false,
)

enum class SearchProblem {
    Offline, Timeout, Busy, AccessDenied, Rejected, Unavailable, InvalidResponse,
}

@Singleton
class DeveloperKnowledgeClient internal constructor(
    private val client: HttpClient,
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
    )

    override suspend fun search(query: String): DocumentationResponse {
        return try {
            val response = client.get(urlString = SEARCH_URL) {
                parameter(key = "query", value = query.trim().take(n = MAX_QUERY_LENGTH))
                parameter(key = "filter", value = ADMOB_FILTER)
                parameter(key = "pageSize", value = 30)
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
                DocumentationResponse(
                    problem = problem,
                    retryAfterSeconds = if (problem == SearchProblem.Busy) response.retryAfterSeconds() else null,
                )
            } else {
                response.body<SearchChunksResponse>().toDocumentationResponse(
                    cacheMaxAgeSeconds = response.cacheMaxAgeSeconds(),
                )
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

private suspend fun HttpResponse.retryAfterSeconds(): Long? {
    headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
    val details = try {
        body<SearchChunksResponse>().error?.details
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // A missing or malformed hint must not turn a known 429 into a decoding error.
        currentCoroutineContext().ensureActive()
        return null
    }
    val delay = details?.firstOrNull { it.type == RETRY_INFO_TYPE }?.retryDelay ?: return null
    val (seconds, fraction) = retryDelayPattern.matchEntire(delay)?.destructured ?: return null
    // Protobuf durations can include nanoseconds. Never retry early by truncating them.
    val rounded = seconds.toLong() + if (fraction.any { it != '0' }) 1 else 0
    return rounded.takeIf { it > 0 }
}

private fun HttpResponse.cacheMaxAgeSeconds(): Long? {
    var maxAge: Long? = null
    var mustRevalidate = false
    for (directive in headers.getAll(HttpHeaders.CacheControl).orEmpty().flatMap { it.split(',') }) {
        when (directive.substringBefore('=').trim().lowercase()) {
            "no-cache", "no-store" -> return 0
            "must-revalidate" -> mustRevalidate = true
            "max-age" -> {
                if (maxAge != null) return 0
                maxAge = directive.substringAfter('=').trim().removeSurrounding("\"")
                    .toLongOrNull()?.takeIf { it >= 0 } ?: return 0
            }
        }
    }
    // Without an explicit lifetime, don't guess when the server requires revalidation.
    if (maxAge == null) return if (mustRevalidate || headers[HttpHeaders.Expires] != null) 0 else null
    val age = headers[HttpHeaders.Age]?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
    return (maxAge - age).coerceAtLeast(0)
}

private fun SearchChunksResponse.toDocumentationResponse(cacheMaxAgeSeconds: Long?): DocumentationResponse {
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
    return DocumentationResponse(results = pages, cacheMaxAgeSeconds = cacheMaxAgeSeconds)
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
