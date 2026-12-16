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
    private val httpClient: HttpClient = createDefaultHttpClient(json)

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
        val response = httpClient.get(urlString = url) { bearerAuth(token = accessToken) }
            .readOrThrow<ListAppsResponse>(url)

        val outputList = response.apps.orEmpty().mapNotNull { app ->
            val appId = app.appId.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val appStoreId = app.linkedAppInfo?.appStoreId ?: return@mapNotNull null

            AdMobApp(
                appId = appId,
                appStoreId = appStoreId,
                displayName = app.linkedAppInfo.displayName
                    ?: app.manualAppInfo?.displayName ?: appId
            )
        }

        return outputList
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

    private fun parseNetworkReport(
        response: JsonArray,
        requestedReportingTimeZone: String,
    ): AdMobNetworkReport {
        var currencyCode = ""
        var startDate = ""
        var endDate = ""
        var matchingRowCount = 0
        var reportingTimeZone = normalizeAdMobReportTimeZone(requestedReportingTimeZone)
        val rows = mutableListOf<AdMobReportRow>()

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
                val reportDate = dimensionValues["DATE"].asObjectOrNull()
                    ?.stringValue("value")
                    .orEmpty()
                    .toReportDate(reportingTimeZone = reportingTimeZone)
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
        )
    }

    private fun JsonObject.toReadableDate(reportingTimeZone: String): String {
        val timeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
        val calendar = Calendar.getInstance(timeZone).apply {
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
        if (length != 8 || any { !it.isDigit() }) return ParsedReportDate(label = this, epochMillis = null)
        return runCatching {
            val reportTimeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
            val input = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
                isLenient = false
                timeZone = reportTimeZone
            }
            val output = SimpleDateFormat("MMM d", Locale.US).apply {
                timeZone = reportTimeZone
            }
            val date = input.parse(this)!!
            ParsedReportDate(
                label = output.format(date),
                epochMillis = date.time,
            )
        }.getOrDefault(ParsedReportDate(label = this, epochMillis = null))
    }

    private fun JsonObject.asLongValue(): Long? =
        stringValue(name = "integerValue").toLongOrNull()
            ?: stringValue(name = "microsValue").toLongOrNull()
            ?: stringValue(name = "decimalValue").toDoubleOrNull()?.toLong()
            ?: stringValue(name = "doubleValue").toDoubleOrNull()?.toLong()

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
    val epochMillis: Long?,
)

@Keep
@Serializable
private data class ListAccountsResponse(
    val account: List<AdMobAccountDto>? = null,
    val accounts: List<AdMobAccountDto>? = null,
)

@Keep
@Serializable
private data class ListAppsResponse(val apps: List<AdMobAppDto>? = null)

@Keep
@Serializable
private data class AdMobAppDto(
    val appId: String,
    val linkedAppInfo: LinkedAppInfoDto? = null,
    val manualAppInfo: ManualAppInfoDto? = null,
)

@Keep
@Serializable
private data class LinkedAppInfoDto(val appStoreId: String? = null, val displayName: String? = null)

@Keep
@Serializable
private data class ManualAppInfoDto(val displayName: String? = null)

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
private data class NetworkReportRequest(
    val reportSpec: NetworkReportSpec,
) {
    companion object {
        fun lastThirtyDays(reportingTimeZone: String): NetworkReportRequest {
            val timeZone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
            val end = Calendar.getInstance(timeZone)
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
            val start = Calendar.getInstance(timeZone).apply {
                timeInMillis = startDateEpochMillis
            }
            val end = Calendar.getInstance(timeZone).apply {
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
