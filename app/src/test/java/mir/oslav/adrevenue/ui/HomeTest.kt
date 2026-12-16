package mir.oslav.adrevenue.ui

import mir.oslav.adrevenue.data.model.HomePeriod
import mir.oslav.adrevenue.ui.home.HomeSelection
import mir.oslav.adrevenue.ui.home.HomeUiState
import org.junit.Assert.*
import org.junit.Test

class HomeTest {
    @Test fun defaultAndPublisherChange() {
        assertEquals(HomePeriod.Today, HomeUiState().period)
        assertNull(HomeUiState().summary)
        val choice = HomeSelection("one", HomePeriod.ThirtyDays)
        assertEquals(HomePeriod.ThirtyDays, choice.forPublisher("one"))
        assertEquals(HomePeriod.Today, choice.forPublisher("two"))
    }
}
