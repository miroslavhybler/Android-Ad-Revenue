package mir.oslav.adrevenue.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdMobGuideCatalogTest {
    private val earnings = DocumentationSearchResult(
        title = "Estimated earnings",
        snippet = "Check impressions and eCPM together.",
        url = "https://developers.google.com/admob/api/v1/reporting",
        isGuide = true,
    )
    private val ecpm = DocumentationSearchResult(
        title = "Understanding eCPM",
        snippet = "## Calculate eCPM\nDivide earnings by **impressions**.",
        url = "https://developers.google.com/admob/api/v1/report-overview",
        isGuide = true,
    )
    private val rates = DocumentationSearchResult(
        title = "Match rate vs. show rate",
        snippet = "Compare requests and impressions.",
        url = "https://developers.google.com/admob/",
        isGuide = true,
    )
    private val guides = listOf(earnings, ecpm, rates)

    @Test
    fun ranksTitleMatchesFirstForQuestionsAndPartialWords() {
        assertEquals(listOf(ecpm, earnings), guides.matchingGuides(query = " What is AdMob ECPM? "))
        assertEquals(listOf(rates), guides.matchingGuides(query = "show   ra"))
    }

    @Test
    fun matchesAcrossTitleAndFormattedBodyInAnyOrder() {
        assertEquals(listOf(ecpm), guides.matchingGuides(query = "impression calculate eCPM"))
        assertEquals(listOf(rates), guides.matchingGuides(query = "requests match"))
        assertTrue(guides.matchingGuides(query = "match eCPM").isEmpty())
    }

    @Test
    fun preservesCatalogOrderForTiesAndBlankInput() {
        assertEquals(guides, guides.matchingGuides(query = "impressions"))
        assertEquals(guides, guides.matchingGuides(query = "  "))
    }

    @Test
    fun avoidsSpuriousMatchesForMissingTermsAndPunctuation() {
        assertTrue(guides.matchingGuides(query = "xyz").isEmpty())
        assertTrue(guides.matchingGuides(query = "???").isEmpty())
        assertTrue(guides.matchingGuides(query = "how do I").isEmpty())
    }
}
