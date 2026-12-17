package mir.oslav.adrevenue.data.network

import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import mir.oslav.adrevenue.core.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AdMobApiClientTest {
    private val json = AppJson.Json

    private fun parse(response: String) = AdMobApiClient(json = json).parseNetworkReport(
        response = json.parseToJsonElement(response).jsonArray,
        requestedReportingTimeZone = "UTC",
    )

    @Test
    fun reportUsesPublisherDatesAndPreservesMissingMetricsAndTrueZeroes() {
        val report = parse(
            """
            [
              {"header": {
                "reportingTimeZone": "America/Los_Angeles",
                "localizationSettings": {"currencyCode": "USD"},
                "dateRange": {
                  "startDate": {"year": 2026, "month": 3, "day": 7},
                  "endDate": {"year": 2026, "month": 3, "day": 9}
                }
              }},
              {"row": {
                "dimensionValues": {"DATE": {"value": "20260308"}},
                "metricValues": {"ESTIMATED_EARNINGS": {"microsValue": "0"}}
              }},
              {"row": {
                "dimensionValues": {
                  "DATE": {"value": "20260309"},
                  "APP": {"value": "sample", "displayLabel": "Demo"},
                  "FORMAT": {"value": "BANNER"},
                  "AD_UNIT": {"value": "unit", "displayLabel": "Top"}
                },
                "metricValues": {
                  "IMPRESSIONS": {"integerValue": "42"},
                  "CLICKS": {"integerValue": 0},
                  "MATCH_RATE": {"doubleValue": 0.75}
                }
              }},
              {"footer": {"matchingRowCount": "3"}}
            ]
            """,
        )

        assertEquals("USD", report.currencyCode)
        assertEquals("America/Los_Angeles", report.reportingTimeZone)
        val start = Calendar.getInstance(TimeZone.getTimeZone(report.reportingTimeZone)).apply {
            clear()
            set(2026, Calendar.MARCH, 8)
        }.timeInMillis
        assertEquals(listOf(start + 23 * 3_600_000L, start), report.rows.map { it.dateEpochMillis })
        val (monday, sunday) = report.rows
        assertEquals("sample", monday.appId)
        assertEquals("Demo", monday.appName)
        assertEquals("BANNER", monday.adFormat)
        assertEquals("unit", monday.adUnitId)
        assertEquals("Top", monday.adUnitName)
        assertNull(monday.estimatedEarningsMicros)
        assertEquals(42L, monday.impressions)
        assertEquals(0L, monday.clicks)
        assertEquals(0.75, requireNotNull(monday.matchRate), 0.0)
        assertEquals(0L, sunday.estimatedEarningsMicros)
        assertNull(sunday.impressions)
        assertNull(sunday.appId)
    }

    @Test
    fun emptyReportIsDifferentFromInterruptedStreamOrInvalidDate() {
        assertTrue(parse("""[{"header":{}},{"footer":{}}]""").rows.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            parse("""[{"header":{}}]""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parse(
                """[{"header":{}},{"row":{"dimensionValues":{"DATE":{"value":"20260230"}}}},{"footer":{}}]""",
            )
        }
    }

    @Test
    fun appDirectoryIncludesManualAndLinkedAppsWithTheSameNameOnDifferentPages() = runBlocking {
        val apps = collectAppPages { pageToken ->
            val page = when (pageToken) {
                null -> """{"apps":[{"appId":"a","manualAppInfo":{"displayName":"Demo"}}],"nextPageToken":"next"}"""
                "next" -> """{"apps":[{"appId":"b","linkedAppInfo":{"appStoreId":"example.app","displayName":"Demo"}}]}"""
                else -> error("Unexpected page")
            }
            json.decodeFromString<ListAppsResponse>(page)
        }
        assertEquals(listOf("a", "b"), apps.map { it.appId })
        assertEquals(listOf("Demo", "Demo"), apps.map { it.displayName })
        assertNull(apps.first().appStoreId)
        assertEquals("example.app", apps.last().appStoreId)
    }
}
