package mir.oslav.adrevenue.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import mir.oslav.adrevenue.ads.AdPrivacy
import mir.oslav.adrevenue.ads.LocalAdPrivacy
import mir.oslav.adrevenue.data.settings.AppSettings
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class AdPrivacySettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun privacyActionTracksFormAvailabilityIndependentlyOfAdPermission() {
        var requests = 0
        val privacy = mutableStateOf(AdPrivacy())
        compose.setContent {
            CompositionLocalProvider(LocalAdPrivacy provides privacy.value) {
                AdRevenueTheme {
                    GeneralSettings(settings = AppSettings(), onAppMode = {}, onDynamicColors = {}, onLocalCache = {})
                }
            }
        }
        val row = compose.onNodeWithTag("settings-ad-privacy")
        row.assertDoesNotExist()
        compose.runOnIdle { privacy.value = AdPrivacy(openOptions = { requests++ }) }
        row.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            privacy.value = privacy.value.copy(busy = true)
        }
        row.assertIsNotEnabled()
        compose.runOnIdle { privacy.value = AdPrivacy(canRequestAds = true) }
        row.assertDoesNotExist()
    }
}
