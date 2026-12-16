package mir.oslav.adrevenue.data.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.core.AdMobApiConstants

@Keep
@Serializable
data class AdMobNetworkReport(
    val currencyCode: String,
    val dateRangeLabel: String,
    val matchingRowCount: Int,
    val rows: List<AdMobReportRow>,
    val reportingTimeZone: String = AdMobApiConstants.FallbackReportTimeZone,
)

@Keep
@Serializable
data class AdMobReportRow(
    val dateLabel: String,
    val appName: String? = null,
    val appId: String? = null,
    val estimatedEarningsMicros: Long?,
    val impressions: Long?,
    val clicks: Long?,
    val matchRate: Double?,
    val impressionRpmMicros: Long?,
    val dateEpochMillis: Long? = null,
    val adFormat: String? = null,
    val adUnitId: String? = null,
    val adUnitName: String? = null,
)
