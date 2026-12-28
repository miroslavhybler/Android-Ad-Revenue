package mir.oslav.adrevenue.ui.auth

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthHeaderMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun earningsAnimateOnFirstVisibleHeaderAndStayCompleteAfterRestoration() {
        val onAuth = mutableStateOf(true)
        val visible = mutableStateOf(false)
        compose.setContent {
            AdRevenueTheme {
                val entries = rememberSaveableStateHolder()
                if (onAuth.value) {
                    entries.SaveableStateProvider(key = "auth") {
                        val progress = rememberEarningsEntrance(visible = visible.value)
                        AuthHeader(
                            modifier = Modifier.testTag("header"),
                            step = AuthStep.SignIn,
                            artworkProgress = if (visible.value) progress else null,
                        )
                    }
                }
            }
        }
        fun frame() = compose.onNodeWithTag("header").captureToImage().asAndroidBitmap()
        fun recompose(change: () -> Unit) {
            compose.runOnIdle(change)
            // Let Android measure the new layout before sampling its illustration.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }

        compose.mainClock.autoAdvance = false
        try {
            recompose { visible.value = true }
            compose.mainClock.advanceTimeBy(80)
            val start = frame()
            compose.mainClock.advanceTimeBy(450)
            val middle = frame()
            compose.mainClock.advanceTimeBy(850)
            val end = frame()
            check(start.height == middle.height && middle.height == end.height) {
                "Header height changed during playback: ${start.height}, ${middle.height}, ${end.height}"
            }
            check(!start.sameAs(middle) && !middle.sameAs(end)) { "Expected a distinct intermediate frame" }

            recompose { visible.value = false }
            compose.mainClock.advanceTimeBy(400)
            check(frame().height < end.height)
            recompose { visible.value = true }
            compose.mainClock.advanceTimeBy(300)
            check(frame().sameAs(end)) { "Header replayed after a layout change" }

            recompose { onAuth.value = false }
            compose.mainClock.advanceTimeBy(80)
            compose.onNodeWithTag("header").assertDoesNotExist()
            recompose { onAuth.value = true }
            compose.mainClock.advanceTimeBy(300)
            check(frame().sameAs(end)) { "Header replayed after state restoration" }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
