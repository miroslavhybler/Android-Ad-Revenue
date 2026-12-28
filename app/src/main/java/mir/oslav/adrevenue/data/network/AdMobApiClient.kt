package mir.oslav.adrevenue.data.network

import androidx.annotation.Keep
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow

@Singleton
class AdMobApiClient @Inject constructor(
    private val json: Json,
) {
    private val httpClient: HttpClient by lazy { createDefaultHttpClient(json) }

    suspend fun listAccounts(accessToken: String): List<AdMobAccount> {
        val url = "${AdMobApiConstants.ApiBaseUrl}/accounts"
        val response = httpClient.get(url) {
            bearerAuth(accessToken)
        }.readOrThrow<ListAccountsResponse>(url)

        return (response.account ?: response.accounts).orEmpty()
            .map { account ->
                AdMobAccount(
                    name = account.name,
                    publisherId = account.publisherId,
                    reportingTimeZone = account.reportingTimeZone,
                    currencyCode = account.currencyCode,
                )
            }
    }

    suspend fun listApps(accessToken: String, accountName: String): List<AdMobApp> {
        val url = "${AdMobApiConstants.ApiBaseUrl}/$accountName/apps"
        return collectAppPages { pageToken ->
            httpClient.get(urlString = url) {
                bearerAuth(token = accessToken)
                pageToken?.let { parameter(key = "pageToken", value = it) }
            }.readOrThrow<ListAppsResponse>(url)
        }
    }

    suspend fun generateNetworkReport(
        accessToken: String,
        accountName: String,
        reportingTimeZone: String,
    ): AdMobNetworkReport = generateNetworkReport(
        accessToken = accessToken,
        accountName = accountName,
        reportingTimeZone = reportingTimeZone,
        request = NetworkReportRequest.lastThirtyDays(
            reportingTimeZone = reportingTimeZone,
        ),
    )

    suspend fun generateNetworkReport(
        accessToken: String,
        accountName: String,
        startDateEpochMillis: Long,
        endDateEpochMillis: Long,
        reportingTimeZone: String,
        includeAppDimension: Boolean = false,
    ): AdMobNetworkReport {
        require(startDateEpochMillis <= endDateEpochMillis) {
            "The report start date must not be after its end date."
        }
        return generateNetworkReport(
            accessToken = accessToken,
            accountName = accountName,
            reportingTimeZone = reportingTimeZone,
            request = NetworkReportRequest.forDateRange(
                startDateEpochMillis = startDateEpochMillis,
                endDateEpochMillis = endDateEpochMillis,
                reportingTimeZone = reportingTimeZone,
                includeAppDimension = includeAppDimension,
            ),
        )
    }

    private suspend fun generateNetworkReport(
        accessToken: String,
        accountName: String,
        reportingTimeZone: String,
        request: NetworkReportRequest,
    ): AdMobNetworkReport {
        val url = "${AdMobApiConstants.ApiBaseUrl}/$accountName/networkReport:generate"
        val response = httpClient.post(urlString = url) {
            bearerAuth(token = accessToken)
            contentType(type = ContentType.Application.Json)
            setBody(body = request)
        }.readOrThrow<JsonArray>(url = url)

        return parseNetworkReport(
            response = response,
            requestedReportingTimeZone = reportingTimeZone,
        )
    }

    private suspend inline fun <reified T> HttpResponse.readOrThrow(url: String): T {
        if (status.value !in 200..299) {
            val body = bodyAsText()
            val message = extractErrorMessage(body) ?: "AdMob API request failed."
            throw AdMobApiException(
                responseCode = status.value,
                url = url,
                responseBody = body,
                message = "AdMob API HTTP ${status.value}: $message",
            )
        }

        return body()
    }

    internal fun parseNetworkReport(
        response: JsonArray,
        requestedReportingTimeZone: String,
    ): AdMobNetworkReport {
        // The API always sends both envelopes, even for an empty report. matchingRowCount
        // is not guaranteed to equal the number of rows sent.
        require(
            response.firstOrNull().asObjectOrNull()?.get("header") is JsonObject &&
                response.lastOrNull().asObjectOrNull()?.get("footer") is JsonObject,
        ) { "Incomplete AdMob report." }
        var currencyCode = ""
        var startDate = ""
        var endDate = ""
        var matchingRowCount = 0
        var dataDelayed = false
        var reportingTimeZone = normalizeAdMobReportTimeZone(requestedReportingTimeZone)
        val rows = mutableListOf<AdMobReportRow>()
        val dates = mutableMapOf<String, ParsedReportDate>()

        response.forEach { entryElement ->
            val entry = entryElement.asObjectOrNull() ?: return@forEach

            entry["header"].asObjectOrNull()?.let { header ->
                header.stringValue("reportingTimeZone")
                    .takeIf { value -> value.isNotBlank() }
                    ?.let { value ->
                        reportingTimeZone = normalizeAdMobReportTimeZone(value)
                    }
                header["localizationSettings"].asObjectOrNull()?.let { localization ->
                    currencyCode = localization.stringValue("currencyCode")
                }
                header["dateRange"].asObjectOrNull()?.let { dateRange ->
                    startDate = dateRange["startDate"].asObjectOrNull()
                        ?.toReadableDate(reportingTimeZone = reportingTimeZone)
                        .orEmpty()
                    endDate = dateRange["endDate"].asObjectOrNull()
                        ?.toReadableDate(reportingTimeZone = reportingTimeZone)
                        .orEmpty()
                }
            }

            entry["row"].asObjectOrNull()?.let { row ->
                val dimensionValues =
                    row["dimensionValues"].asObjectOrNull() ?: JsonObject(emptyMap())
                val metricValues = row["metricValues"].asObjectOrNull() ?: JsonObject(emptyMap())
                val dateValue = dimensionValues["DATE"].asObjectOrNull()
                    ?.stringValue("value")
                    .orEmpty()
                val reportDate = dates.getOrPut(dateValue) {
                    dateValue.toReportDate(reportingTimeZone = reportingTimeZone)
                }
                val appDimension = dimensionValues["APP"].asObjectOrNull()
                val appId = appDimension?.stringValue("value")?.takeIf { it.isNotBlank() }
                val appName = appDimension
                    ?.stringValue("displayLabel")
                    ?.takeIf { it.isNotBlank() }
                    ?: appId
                        ?.takeIf { it.isNotBlank() }
                val formatDimension = dimensionValues["FORMAT"].asObjectOrNull()
                val adFormat = formatDimension
                    ?.stringValue("displayLabel")
                    ?.takeIf { it.isNotBlank() }
                    ?: formatDimension
                        ?.stringValue("value")
                        ?.takeIf { it.isNotBlank() }
                rows += AdMobReportRow(
                    dateLabel = reportDate.label,
                    appName = appName,
                    appId = appId,
                    estimatedEarningsMicros = metricValues["ESTIMATED_EARNINGS"].asObjectOrNull()
                        ?.asLongValue(),
                    adRequests = metricValues["AD_REQUESTS"].asObjectOrNull()
                        ?.stringValue("integerValue")?.toLongOrNull()?.takeIf { it >= 0L },
                    impressions = metricValues["IMPRESSIONS"].asObjectOrNull()?.asLongValue(),
                    clicks = metricValues["CLICKS"].asObjectOrNull()?.asLongValue(),
                    matchRate = metricValues["MATCH_RATE"].asObjectOrNull()?.asDoubleValue(),
                    impressionRpmMicros = metricValues["IMPRESSION_RPM"].asObjectOrNull()
                        ?.asLongValue(),
                    dateEpochMillis = reportDate.epochMillis,
                    adFormat = adFormat,
                    adUnitId = dimensionValues["AD_UNIT"].asObjectOrNull()?.stringValue("value"),
                    adUnitName = dimensionValues["AD_UNIT"].asObjectOrNull()?.stringValue("displayLabel"),
                )
            }

            entry["footer"].asObjectOrNull()?.let { footer ->
                matchingRowCount = footer.intValue("matchingRowCount")
                dataDelayed = (footer["warnings"] as? JsonArray)?.any {
                    it.asObjectOrNull()?.stringValue("type") == "DATA_DELAYED"
                } == true
            }
        }

        return AdMobNetworkReport(
            currencyCode = currencyCode,
            dateRangeLabel = listOf(startDate, endDate)
                .filter { it.isNotBlank() }
                .joinToString(" - "),
            matchingRowCount = matchingRowCount,
            rows = rows.sortedByDescending { it.dateEpochMillis ?: Long.MIN_VALUE },
            reportingTimeZone = reportingTimeZone,
            dataDelayed = dataDelayed,
        )
    }

    private fun JsonObject.toReadableDate(reportingTimeZone: String): String {
        val timeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
        val calendar = Calendar.getInstance(timeZone, Locale.US).apply {
            clear()
            set(Calendar.YEAR, intValue("year"))
            set(Calendar.MONTH, intValue("month") - 1)
            set(Calendar.DAY_OF_MONTH, intValue("day"))
        }
        return SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
            this.timeZone = timeZone
        }.format(calendar.time)
    }

    private fun String.toReportDate(reportingTimeZone: String): ParsedReportDate {
        require(length == 8 && all { it in '0'..'9' }) { "Missing or malformed report date." }
        val reportTimeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
        val input = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = reportTimeZone }
        val date = requireNotNull(input.parse(this))
        // A zone can skip midnight. Allow the first instant of the same day, but never
        // silently fold an invalid date (e.g. February 30) into another day's earnings.
        require(input.format(date) == this) { "Invalid report date." }
        val output = SimpleDateFormat("MMM d", Locale.US).apply { timeZone = reportTimeZone }
        return ParsedReportDate(label = output.format(date), epochMillis = date.time)
    }

    private fun JsonObject.asLongValue(): Long? =
        stringValue(name = "integerValue").toLongOrNull()
            ?: stringValue(name = "microsValue").toLongOrNull()

    private fun JsonObject.asDoubleValue(): Double? =
        stringValue(name = "decimalValue").toDoubleOrNull()
            ?: stringValue(name = "doubleValue").toDoubleOrNull()
            ?: stringValue(name = "integerValue").toDoubleOrNull()
            ?: stringValue(name = "microsValue").toDoubleOrNull()
                ?.div(other = 1_000_000.0)

    private fun extractErrorMessage(body: String): String? =
        runCatching {
            json.parseToJsonElement(string = body)
                .asObjectOrNull()
                ?.get(key = "error")
                .asObjectOrNull()
                ?.stringValue(name = "message")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()

    private fun JsonObject.stringValue(name: String): String =
        (get(name) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.intValue(name: String): Int =
        stringValue(name).toIntOrNull()
            ?: (get(name) as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

    private companion object {
        fun createDefaultHttpClient(json: Json): HttpClient = HttpClient(engineFactory = OkHttp) {
            expectSuccess = false
            install(plugin = ContentNegotiation) {
                json(json = json)
            }
            install(plugin = HttpTimeout) {
                connectTimeoutMillis = AdMobApiConstants.ConnectTimeoutMillis
                requestTimeoutMillis = AdMobApiConstants.ReadTimeoutMillis
                socketTimeoutMillis = AdMobApiConstants.ReadTimeoutMillis
            }
        }
    }
}

private data class ParsedReportDate(
    val label: String,
    val epochMillis: Long,
)

@Keep
@Serializable
private data class ListAccountsResponse(
    val account: List<AdMobAccountDto>? = null,
    val accounts: List<AdMobAccountDto>? = null,
)

@Keep
@Serializable
internal data class ListAppsResponse(
    val apps: List<AdMobAppDto> = emptyList(),
    val nextPageToken: String? = null,
)

internal suspend fun collectAppPages(
    fetchPage: suspend (String?) -> ListAppsResponse,
): List<AdMobApp> {
    val apps = linkedMapOf<String, AdMobApp>()
    val seenTokens = mutableSetOf<String>()
    var pageToken: String? = null
    do {
        val page = fetchPage(pageToken)
        for (app in page.apps) {
            if (app.appId.isBlank()) continue
            apps[app.appId] = AdMobApp(
                appId = app.appId,
                appStoreId = app.linkedAppInfo?.appStoreId?.takeIf { it.isNotBlank() },
                displayName = app.linkedAppInfo?.displayName?.takeIf { it.isNotBlank() }
                    ?: app.manualAppInfo?.displayName?.takeIf { it.isNotBlank() }
                    ?: app.appId,
            )
        }
        pageToken = page.nextPageToken?.takeIf { it.isNotBlank() }
        check(pageToken == null || seenTokens.add(pageToken)) { "Repeated AdMob app page." }
    } while (pageToken != null)
    return apps.values.toList()
}

@Keep
@Serializable
internal data class AdMobAppDto(
    val appId: String,
    val linkedAppInfo: LinkedAppInfoDto? = null,
    val manualAppInfo: ManualAppInfoDto? = null,
)

@Keep
@Serializable
internal data class LinkedAppInfoDto(val appStoreId: String? = null, val displayName: String? = null)

@Keep
@Serializable
internal data class ManualAppInfoDto(val displayName: String? = null)

@Keep
@Serializable
private data class AdMobAccountDto(
    val name: String,
    val publisherId: String = "",
    val reportingTimeZone: String = "",
    val currencyCode: String = "",
)

@Keep
@Serializable
internal class NetworkReportRequest private constructor(
    private val reportSpec: NetworkReportSpec,
) {
    companion object {
        fun lastThirtyDays(reportingTimeZone: String): NetworkReportRequest {
            val timeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
            val end = Calendar.getInstance(timeZone, Locale.US)
            val start = end.clone() as Calendar
            start.add(Calendar.DAY_OF_MONTH, -29)

            return forCalendars(start = start, end = end)
        }

        fun forDateRange(
            startDateEpochMillis: Long,
            endDateEpochMillis: Long,
            reportingTimeZone: String,
            includeAppDimension: Boolean = false,
        ): NetworkReportRequest {
            val timeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
            val start = Calendar.getInstance(timeZone, Locale.US).apply {
                timeInMillis = startDateEpochMillis
            }
            val end = Calendar.getInstance(timeZone, Locale.US).apply {
                timeInMillis = endDateEpochMillis
            }
            return forCalendars(start = start, end = end, includeAppDimension = includeAppDimension)
        }

        private fun forCalendars(start: Calendar, end: Calendar, includeAppDimension: Boolean = false): NetworkReportRequest {
            return NetworkReportRequest(
                reportSpec = NetworkReportSpec(
                    dateRange = NetworkReportDateRange(
                        startDate = start.toAdMobDate(),
                        endDate = end.toAdMobDate(),
                    ),
                    // Omit reportSpec.timeZone so AdMob uses the publisher account default.
                    dimensions = if (includeAppDimension) {
                        AdMobApiConstants.StatisticsReportDimensions
                    } else {
                        AdMobApiConstants.NetworkReportDimensions
                    },
                    metrics = AdMobApiConstants.NetworkReportMetrics,
                ),
            )
        }

        private fun Calendar.toAdMobDate(): NetworkReportDate =
            NetworkReportDate(
                year = get(Calendar.YEAR),
                month = get(Calendar.MONTH) + 1,
                day = get(Calendar.DAY_OF_MONTH),
            )
    }
}

@Keep
@Serializable
private data class NetworkReportSpec(
    val dateRange: NetworkReportDateRange,
    val dimensions: List<String>,
    val metrics: List<String>,
)

@Keep
@Serializable
private data class NetworkReportDateRange(
    val startDate: NetworkReportDate,
    val endDate: NetworkReportDate,
)

@Keep
@Serializable
private data class NetworkReportDate(
    val year: Int,
    val month: Int,
    val day: Int,
)
