package mir.oslav.adrevenue.ads

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeBannerTest {
    @Test
    fun widePhonesStayCompactAndTabletsCanUseMoreHeight() {
        assertEquals(60, bannerMaxHeightDp(windowWidth = 412, windowHeight = 915))
        assertEquals(50, bannerMaxHeightDp(windowWidth = 915, windowHeight = 412))
        assertEquals(90, bannerMaxHeightDp(windowWidth = 600, windowHeight = 960))
        assertEquals(90, bannerMaxHeightDp(windowWidth = 1280, windowHeight = 800))
    }
}
