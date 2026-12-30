package io.github.upasnarayan.midnightchess

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class LoadingIndicatorTest {
    @get:Rule val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 1f
    })

    @Test fun loadingRingStartsVisibleAndRotatesInsteadOfShowingAStaticStub() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xffc5e99a))) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingContent() }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        val first = compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).captureToImage().toPixelMap()
        var colored = 0
        for (y in 0 until first.height) for (x in 0 until first.width) {
            if (first[x, y].green > .6f && first[x, y].red > .4f && first[x, y].blue < .8f) colored++
        }
        assertTrue("The ring must be visible from its first frame", colored > first.width * first.height / 10)
        compose.mainClock.advanceTimeBy(250)
        val next = compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).captureToImage().toPixelMap()
        var changed = 0
        for (y in 0 until first.height) for (x in 0 until first.width) {
            if (first[x, y] != next[x, y]) changed++
        }
        assertTrue("The loading ring must animate", changed > first.width * first.height / 20)
    }
}
