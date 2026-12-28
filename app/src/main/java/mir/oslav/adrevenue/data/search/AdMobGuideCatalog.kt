package mir.oslav.adrevenue.data.search

import android.content.Context
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import mir.oslav.adrevenue.R

private const val ADMOB = "https://developers.google.com/admob/"
private const val METRIC = "${ADMOB}api/reference/rest/v1/accounts.networkReport/generate#Metric.ENUM_VALUES."
private const val FORMATS = "${ADMOB}android/quick-start#select_an_ad_format"
private const val MEDIATION = "${ADMOB}android/mediation"
private const val TEST_ADS = "${ADMOB}android/test-ads"
private const val PRIVACY = "${ADMOB}android/privacy"

class AdMobGuideCatalog @Inject constructor(
    @ApplicationContext context: Context,
) {
    val guides: List<DocumentationSearchResult> = listOf(
        context.guide(
            title = R.string.guide_admob_title,
            body = R.string.guide_admob_body,
            url = ADMOB,
        ),
        context.guide(
            title = R.string.guide_ecpm_title,
            body = R.string.guide_ecpm_body,
            url = "${METRIC}IMPRESSION_RPM",
        ),
        context.guide(
            title = R.string.guide_requests_title,
            body = R.string.guide_requests_body,
            url = "${METRIC}AD_REQUESTS",
        ),
        context.guide(
            title = R.string.guide_rates_title,
            body = R.string.guide_rates_body,
            url = "${METRIC}MATCH_RATE",
        ),
        context.guide(
            title = R.string.guide_earnings_title,
            body = R.string.guide_earnings_body,
            url = "${METRIC}ESTIMATED_EARNINGS",
        ),
        context.guide(
            title = R.string.guide_formats_title,
            body = R.string.guide_formats_body,
            url = FORMATS,
        ),
        context.guide(
            title = R.string.guide_mediation_title,
            body = R.string.guide_mediation_body,
            url = MEDIATION,
        ),
        context.guide(
            title = R.string.guide_testing_title,
            body = R.string.guide_testing_body,
            url = TEST_ADS,
        ),
        context.guide(
            title = R.string.guide_privacy_title,
            body = R.string.guide_privacy_body,
            url = PRIVACY,
        ),
    )
}

private fun Context.guide(
    @StringRes title: Int,
    @StringRes body: Int,
    url: String,
) = DocumentationSearchResult(
    title = getString(title),
    snippet = getString(body),
    url = url,
    isGuide = true,
)

private val word = Regex(pattern = """[\p{L}\p{N}]+""")
private val questionWords = setOf(
    "a", "an", "the", "what", "how", "why", "is", "are", "does", "do", "can", "i", "my",
    "of", "in", "to", "for", "and", "vs",
)

private fun String.words() = word.findAll(input = lowercase()).map { it.value }.toList()

internal fun List<DocumentationSearchResult>.matchingGuides(
    query: String,
): List<DocumentationSearchResult> {
    if (query.isBlank()) return this
    val terms = query.words().distinct().filterNot { it in questionWords }
    if (terms.isEmpty()) return emptyList()

    // Let people type questions like “What is eCPM?” and partial terms like “match ra”.
    val keywords = if (terms.size > 1) terms - "admob" else terms
    return filter { guide ->
        val words = guide.title.words() + guide.snippet.words()
        keywords.all { term -> words.any { it.startsWith(prefix = term) } }
    }.sortedByDescending { guide ->
        val title = guide.title.words()
        keywords.count { term -> title.any { it.startsWith(prefix = term) } }
    }
}
