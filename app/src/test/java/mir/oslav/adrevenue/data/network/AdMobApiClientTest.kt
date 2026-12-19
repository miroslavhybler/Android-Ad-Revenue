package mir.oslav.adrevenue.data.network

import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun delayedReportWarningSurvivesParsingEvenWithOtherWarnings() {
        val report = parse("""[{"header":{}},{"footer":{"warnings":[{"type":"OTHER"},{"type":"DATA_DELAYED"}]}}]""")
        assertTrue(report.dataDelayed)
        assertFalse(parse("""[{"header":{}},{"footer":{"warnings":[{"type":"OTHER"}]}}]""").dataDelayed)
        assertFalse(parse("""[{"header":{}},{"footer":{}}]""").dataDelayed)
    }

    @Test
    fun serializedReportRequestsIncludeCountsForBothCompatibleDimensionSets() {
        val metrics = setOf(
            "ESTIMATED_EARNINGS", "AD_REQUESTS", "IMPRESSIONS", "CLICKS", "MATCH_RATE", "IMPRESSION_RPM",
        )
        assertEquals("https://www.googleapis.com/auth/admob.readonly", AdMobApiConstants.ReadonlyScope)
        for (detail in listOf(false, true)) {
            val request = NetworkReportRequest.forDateRange(
                startDateEpochMillis = 1_772_611_200_000L,
                endDateEpochMillis = 1_773_126_000_000L,
                reportingTimeZone = "America/Los_Angeles",
                includeAppDimension = detail,
            )
            val spec = json.encodeToJsonElement(request).jsonObject.getValue("reportSpec").jsonObject
            val dimensions = spec.getValue("dimensions").jsonArray.map { it.jsonPrimitive.content }
            val expected = if (detail) listOf("DATE", "APP", "FORMAT", "AD_UNIT") else listOf("DATE")
            assertEquals(expected, dimensions)
            val requested = spec.getValue("metrics").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(metrics, requested.toSet())
            assertEquals(metrics.size, requested.size)
            assertFalse(spec.containsKey("timeZone"))
            assertEquals(
                json.parseToJsonElement(
                    """
                    {
                      "startDate": {"year": 2026, "month": 3, "day": 4},
                      "endDate": {"year": 2026, "month": 3, "day": 10}
                    }
                    """,
                ),
                spec.getValue("dateRange"),
            )
        }
    }

    @Test
    fun adRequestsPreserveIntegerPrecisionAndMissingCountsNeverInvalidateOtherReadings() {
        val samples = listOf(
            """{"integerValue":"12500"}""" to 12_500L,
            """{"integerValue":0}""" to 0L,
            """{"integerValue":9007199254740993}""" to 9_007_199_254_740_993L,
            """{"integerValue":"9223372036854775807"}""" to Long.MAX_VALUE,
            """{"integerValue":"9223372036854775808"}""" to null,
            """{"integerValue":"-1"}""" to null,
            """{"integerValue":"1.5"}""" to null,
            """{"integerValue":null}""" to null,
            """{"integerValue":"unknown","microsValue":"12500"}""" to null,
            """{"doubleValue":12500.0}""" to null,
            null to null,
        )
        for (detail in listOf(false, true)) {
            val dimensions = if (detail) {
                """
                , "APP": {"value":"example-app"},
                  "FORMAT": {"value":"BANNER"},
                  "AD_UNIT": {"value":"example-unit"}
                """
            } else ""
            for ((sample, expected) in samples) {
                val metric = sample?.let { """, "AD_REQUESTS": $it""" }.orEmpty()
                val report = parse(
                    """
                    [
                      {"header":{"localizationSettings":{"currencyCode":"USD"}}},
                      {"row":{
                        "dimensionValues":{"DATE":{"value":"20260304"} $dimensions},
                        "metricValues":{
                          "ESTIMATED_EARNINGS":{"microsValue":"10000000"},
                          "IMPRESSIONS":{"integerValue":"10000"},
                          "MATCH_RATE":{"doubleValue":0.8}
                          $metric
                        }
                      }},
                      {"footer":{"matchingRowCount":"1"}}
                    ]
                    """,
                )
                val row = report.rows.single()
                assertEquals(expected, row.adRequests)
                assertEquals(10_000_000L, row.estimatedEarningsMicros)
                assertEquals(10_000L, row.impressions)
                assertEquals(if (detail) "example-app" else null, row.appId)
                assertEquals(if (detail) "BANNER" else null, row.adFormat)
                assertEquals(if (detail) "example-unit" else null, row.adUnitId)
            }
        }
    }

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
