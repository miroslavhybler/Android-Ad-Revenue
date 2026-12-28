package mir.oslav.adrevenue.data.cache

import kotlinx.serialization.encodeToString
import mir.oslav.adrevenue.core.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CachedAdMobSnapshotTest {
    private val json = AppJson.Json
    private val oldCache = """
        {
          "statisticsReports":[{
            "accountName":"accounts/example",
            "startDateEpochMillis":1772611200000,
            "endDateEpochMillis":1772611200000,
            "refreshedAtEpochMillis":1772697600000,
            "includesAdUnits":true,
            "summaryRows":[{
              "dateLabel":"Mar 4","dateEpochMillis":1772611200000,
              "estimatedEarningsMicros":10000000,"impressions":10000,
              "clicks":25,"matchRate":0.8,"impressionRpmMicros":1000000
            }],
            "report":{
              "currencyCode":"USD","dateRangeLabel":"Mar 4","matchingRowCount":1,
              "rows":[{
                "dateLabel":"Mar 4","dateEpochMillis":1772611200000,
                "appId":"example","adFormat":"BANNER","adUnitId":"unit",
                "estimatedEarningsMicros":10000000,"impressions":10000,
                "clicks":25,"matchRate":0.8,"impressionRpmMicros":1000000
              }]
            }
          }]
        }
    """

    @Test
    fun legacyAccountAndAppRowsKeepTheirReadingsWithoutInventingRequests() {
        val saved = json.decodeFromString<CachedAdMobSnapshot>(oldCache).statisticsReports.single()
        val account = requireNotNull(saved.summaryRows).single()
        val app = saved.report.rows.single()
        assertNull(account.adRequests)
        assertNull(app.adRequests)
        assertEquals(10_000_000L, account.estimatedEarningsMicros)
        assertEquals(10_000L, app.impressions)
        assertEquals("example", app.appId)
    }

    @Test
    fun requestCountsSurviveSnapshotSerializationOnBothReports() {
        val legacy = json.decodeFromString<CachedAdMobSnapshot>(oldCache).statisticsReports.single()
        for (count in listOf(0L, 9_007_199_254_740_993L)) {
            val saved = legacy.copy(
                summaryRows = requireNotNull(legacy.summaryRows).map { it.copy(adRequests = count) },
                report = legacy.report.copy(rows = legacy.report.rows.map { it.copy(adRequests = count) }),
            )
            val snapshot = CachedAdMobSnapshot(statisticsReports = listOf(saved))
            val restored = json.decodeFromString<CachedAdMobSnapshot>(json.encodeToString(snapshot))
            assertEquals(snapshot, restored)
        }
    }
}
