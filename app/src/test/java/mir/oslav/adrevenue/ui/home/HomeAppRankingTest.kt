package mir.oslav.adrevenue.ui.home

import mir.oslav.adrevenue.data.model.AdMobApp
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAppRankingTest {
    private val shared = AdMobApp(appId = "b", displayName = "Budget", appStoreId = "example.b")
    private val unlinked = AdMobApp(appId = "a", displayName = " budget ")
    private val best = AdMobApp(appId = "best", displayName = "Trail Notes")
    private val zero = AdMobApp(appId = "zero", displayName = "Weather")
    private val missing = AdMobApp(appId = "missing", displayName = "A guide")
    private val absent = AdMobApp(appId = "absent", displayName = "Studio")
    private val other = AdMobApp(appId = "other", displayName = "Almanac")
    private val directory = listOf(shared, zero, absent, missing, best, unlinked, other)
    private val amounts = mapOf(
        shared.appId to 2_220_000L,
        unlinked.appId to 2_220_000L,
        best.appId to 7_100_000L,
        zero.appId to 0L,
        missing.appId to null,
        other.appId to 2_220_000L,
    )

    @Test
    fun tiedAmountsUseNameThenIdWithConfirmedZeroAheadOfEveryMissingAmount() {
        val expected = listOf(best, other, unlinked, shared, zero, missing, absent)
        assertEquals(expected, rankHomeApps(directory, amounts))
        assertEquals(expected, rankHomeApps(directory.reversed() + shared, amounts))
    }

    @Test
    fun sameDirectoryReordersOnOneMicroOfDifferenceAndKeepsValuesWithTheirAppIds() {
        val updated = amounts + mapOf(shared.appId to 7_100_001L, other.appId to -1L)
        val ranked = rankHomeApps(directory, updated)
        assertEquals(listOf(shared, best, unlinked, zero, other, missing, absent), ranked)
        assertEquals(listOf(7_100_001L, 7_100_000L, 2_220_000L, 0L, -1L, null, null), ranked.map {
            updated[it.appId]
        })
        assertEquals(best, rankHomeApps(directory, amounts).first())
    }

    @Test
    fun duplicateNamesKeepUniqueStoreLinksAndFallBackToIdsForUnlinkedOrSharedListings() {
        val expected = mapOf(unlinked.appId to unlinked.appId, shared.appId to "example.b")
        assertEquals(expected, homeAppQualifiers(rankHomeApps(directory, amounts)))
        val retired = shared.copy(appId = "retired")
        val ranked = rankHomeApps(directory + retired, amounts + (retired.appId to 99_000_000L))
        assertEquals(retired, ranked.first())
        assertEquals(mapOf("a" to "a", "b" to "b", "retired" to "retired"), homeAppQualifiers(ranked))
    }
}
